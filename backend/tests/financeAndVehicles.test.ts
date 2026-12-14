import { describe, expect, it } from 'vitest';
import { FinanceService } from '@backend/modules/finance/financeService';
import { VehiclesService } from '@backend/modules/vehicles/vehiclesService';
import { ApiError } from '@backend/shared/errors';
import { BackendStore } from '@backend/shared/store';

describe('Finance & Vehicle Petrol Linking (Minor Units, Deduplication, Transfers)', () => {
  const ctx = { userId: 'user-1', email: 'aman@example.test', role: 'owner' as const };

  it('computes live balances in integer paise, prevents double-counted transfers, and blocks duplicate importHash', () => {
    const store = new BackendStore();
    const finance = new FinanceService(store);

    const bank = finance.createAccount(ctx, { name: 'Bank', type: 'bank', openingBalanceMinor: 100000 });
    const cash = finance.createAccount(ctx, { name: 'Cash', type: 'cash', openingBalanceMinor: 20000 });

    // Self-transfer rejected
    expect(() =>
      finance.createTransaction(ctx, {
        type: 'transfer',
        amountMinor: 10000,
        accountId: bank.id,
        toAccountId: bank.id,
        category: 'Transfer',
        date: '2026-12-14',
        description: 'Invalid self transfer',
      }),
    ).toThrowError(ApiError);

    // Transfer ₹200 from bank -> cash
    finance.createTransaction(ctx, {
      type: 'transfer',
      amountMinor: 20000,
      accountId: bank.id,
      toAccountId: cash.id,
      category: 'Transfer',
      date: '2026-12-14',
      description: 'ATM withdrawal',
    });

    const hash = finance.buildImportHash(ctx.userId, '2026-12-14', 15000, bank.id, 'Petrol');
    finance.createTransaction(ctx, {
      type: 'expense',
      amountMinor: 15000,
      accountId: bank.id,
      category: 'Transport',
      date: '2026-12-14',
      description: 'Petrol',
      importHash: hash,
    });

    // Duplicate importHash rejected
    expect(() =>
      finance.createTransaction(ctx, {
        type: 'expense',
        amountMinor: 15000,
        accountId: bank.id,
        category: 'Transport',
        date: '2026-12-14',
        description: 'Petrol',
        importHash: hash,
      }),
    ).toThrowError(/Duplicate transaction/i);

    const report = finance.getMonthlyReport(ctx, '2026-12');
    expect(report.expenseMinor).toBe(15000);
    expect(report.incomeMinor).toBe(0);
    expect(report.transferVolumeMinor).toBe(20000);
    expect(report.totalBalanceMinor).toBe(105000); // 100000 + 20000 - 15000
    expect(report.accountBalances.find((a) => a.accountId === bank.id)?.balanceMinor).toBe(65000);
    expect(report.accountBalances.find((a) => a.accountId === cash.id)?.balanceMinor).toBe(40000);
  });

  it('links vehicle fuel log to an existing petrol transaction without duplicating expense', () => {
    const store = new BackendStore();
    const finance = new FinanceService(store);
    const vehicles = new VehiclesService(store);

    const bank = finance.createAccount(ctx, { name: 'Bank', type: 'bank', openingBalanceMinor: 50000 });
    const petrolTx = finance.createTransaction(ctx, {
      type: 'expense',
      amountMinor: 15000,
      accountId: bank.id,
      category: 'Transport',
      date: '2026-12-14',
      description: 'IndianOil Petrol',
    });

    const bike = vehicles.registerVehicle(ctx, { name: 'Apache', vehicleType: 'bike', odometerKm: 10000 });
    const log = vehicles.logFuel(ctx, {
      vehicleId: bike.id,
      fillDate: '2026-12-14',
      liters: 1.5,
      amountMinor: 15000,
      odometerKm: 10075,
      linkedTransactionId: petrolTx.id,
    });

    expect(log.computedMileageKmpl).toBe(50);
    expect(finance.listTransactions(ctx)).toHaveLength(1); // Not duplicated!

    // Linking same transaction twice rejected
    expect(() =>
      vehicles.logFuel(ctx, {
        vehicleId: bike.id,
        fillDate: '2026-12-14',
        liters: 1.5,
        amountMinor: 15000,
        linkedTransactionId: petrolTx.id,
      }),
    ).toThrowError(ApiError);
  });
});
