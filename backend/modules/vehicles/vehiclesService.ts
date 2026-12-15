import type { AuthContext } from '@backend/shared/authGuard';
import { ApiError } from '@backend/shared/errors';
import { BackendStore, type FuelLogRow, type VehicleRow } from '@backend/shared/store';
import { AuthService } from '@backend/modules/auth/authService';
import { FinanceService } from '@backend/modules/finance/financeService';

export class VehiclesService {
  private readonly auth: AuthService;
  private readonly finance: FinanceService;

  constructor(private readonly store: BackendStore) {
    this.auth = new AuthService(store);
    this.finance = new FinanceService(store);
  }

  public registerVehicle(
    ctx: AuthContext,
    input: { name: string; vehicleType?: VehicleRow['vehicleType']; odometerKm?: number; linkedLoanId?: string },
  ): VehicleRow {
    const authed = this.auth.authorize(ctx);
    const id = crypto.randomUUID();
    const vehicle: VehicleRow = {
      id,
      userId: authed.userId,
      name: input.name.trim(),
      vehicleType: input.vehicleType ?? 'bike',
      odometerKm: input.odometerKm ?? 0,
      linkedLoanId: input.linkedLoanId,
    };
    this.store.vehicles.set(id, vehicle);
    return vehicle;
  }

  /**
   * Logs fuel while either linking an existing petrol transaction OR creating a single
   * finance expense (never creating duplicate expenses when linkedTransactionId is passed).
   */
  public logFuel(
    ctx: AuthContext,
    input: {
      vehicleId: string;
      fillDate: string;
      liters: number;
      amountMinor: number;
      odometerKm?: number;
      linkedTransactionId?: string;
      accountIdForNewExpense?: string;
      notes?: string;
    },
  ): FuelLogRow {
    const authed = this.auth.authorize(ctx);
    const vehicle = this.store.vehicles.get(input.vehicleId);
    if (!vehicle || vehicle.userId !== authed.userId) {
      throw new ApiError(404, 'NOT_FOUND', 'Vehicle not found.');
    }
    if (input.liters <= 0 || input.amountMinor <= 0) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Liters and fuel amount must be positive.');
    }

    let linkedTxId = input.linkedTransactionId;
    if (linkedTxId) {
      const tx = this.store.transactions.get(`${authed.userId}:${linkedTxId}`);
      if (!tx || tx.deletedAt) {
        throw new ApiError(404, 'NOT_FOUND', 'Linked petrol transaction not found.');
      }
      // Prevent linking the same transaction twice to different fuel logs
      const alreadyLinked = this.store.fuelLogs.find(
        (f) => f.userId === authed.userId && f.linkedTransactionId === linkedTxId,
      );
      if (alreadyLinked) {
        throw new ApiError(409, 'DUPLICATE_EVENT', 'Transaction is already linked to a fuel log.');
      }
    } else if (input.accountIdForNewExpense) {
      const tx = this.finance.createTransaction(authed, {
        type: 'expense',
        amountMinor: input.amountMinor,
        accountId: input.accountIdForNewExpense,
        category: 'Transport',
        essentiality: 'essential',
        date: input.fillDate,
        description: `Petrol · ${vehicle.name}`,
      });
      linkedTxId = tx.id;
    }

    let computedMileageKmpl: number | undefined;
    if (input.odometerKm !== undefined && input.odometerKm > vehicle.odometerKm) {
      const distance = input.odometerKm - vehicle.odometerKm;
      computedMileageKmpl = Number((distance / input.liters).toFixed(2));
      vehicle.odometerKm = input.odometerKm;
    }

    const fuelLog: FuelLogRow = {
      id: crypto.randomUUID(),
      userId: authed.userId,
      vehicleId: vehicle.id,
      fillDate: input.fillDate,
      liters: input.liters,
      amountMinor: input.amountMinor,
      odometerKm: input.odometerKm,
      computedMileageKmpl,
      linkedTransactionId: linkedTxId,
      notes: input.notes,
    };
    this.store.fuelLogs.push(fuelLog);
    return fuelLog;
  }
}
