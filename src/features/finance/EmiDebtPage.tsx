import React, { useMemo, useState } from 'react';
import { Calculator, CheckCircle2, CreditCard, Info, Plus, Trash2 } from 'lucide-react';
import {
  Badge,
  Button,
  Card,
  CardHeader,
  EmptyState,
  Field,
  Input,
  KpiCard,
  Modal,
  PageHeader,
  ProgressBar,
  Select,
} from '@/components/ui';
import { db } from '@/db/database';
import { useAccounts, useLoanPayments, useLoans, usePreferences } from '@/db/hooks';
import { todayIso } from '@/lib/dates';
import { analyzeLoan, simulateExtraLoanRepayment } from '@/lib/financeMath';
import { formatMoney, parseToMinor, sumMinor } from '@/lib/money';
import { generateId } from '@/lib/utils';
import { useAppStore } from '@/stores/useAppStore';
import { loanSchema } from '@/types/schemas';
import type { Loan } from '@/types/domain';

export default function EmiDebtPage() {
  const prefs = usePreferences();
  const loans = useLoans();
  const loanPayments = useLoanPayments();
  const accounts = useAccounts();
  const pushToast = useAppStore((s) => s.pushToast);

  const activeAccounts = useMemo(() => accounts.filter((a) => !a.isArchived), [accounts]);
  const today = todayIso(prefs.timezone);

  // Add/Edit Loan Modal
  const [modalOpen, setModalOpen] = useState(false);
  const [name, setName] = useState('');
  const [lender, setLender] = useState('');
  const [principalMajor, setPrincipalMajor] = useState('');
  const [rate, setRate] = useState('');
  const [emiMajor, setEmiMajor] = useState('');
  const [totalInst, setTotalInst] = useState('');
  const [paidInst, setPaidInst] = useState('0');
  const [startDate, setStartDate] = useState(today);
  const [paymentDay, setPaymentDay] = useState('10');
  const [notes, setNotes] = useState('');
  const [error, setError] = useState('');

  // Extra repayment simulator state
  const [calcLoanId, setCalcLoanId] = useState<string>('');
  const [extraMonthlyMajor, setExtraMonthlyMajor] = useState('2000');

  const analyses = useMemo(() => loans.map(analyzeLoan), [loans]);

  const totalMonthlyEmiMinor = useMemo(
    () =>
      sumMinor(
        analyses
          .filter((a) => a.remainingInstallments === null || a.remainingInstallments > 0)
          .map((a) => a.loan.emiMinor),
      ),
    [analyses],
  );

  const knownOutstandingMinor = useMemo(() => {
    const known = analyses.filter((a) => a.outstandingPrincipalMinor !== null);
    if (known.length === 0) return null;
    return sumMinor(known.map((a) => a.outstandingPrincipalMinor ?? 0));
  }, [analyses]);

  const selectedCalcLoan = loans.find((l) => l.id === calcLoanId) ?? loans[0] ?? null;
  const extraSim = useMemo(() => {
    if (!selectedCalcLoan) return null;
    return simulateExtraLoanRepayment(selectedCalcLoan, parseToMinor(extraMonthlyMajor));
  }, [selectedCalcLoan, extraMonthlyMajor]);

  const handleSaveLoan = async (e: React.FormEvent) => {
    e.preventDefault();
    const now = new Date().toISOString();
    const payload: Loan = {
      id: generateId(),
      name: name.trim(),
      lender: lender.trim() || undefined,
      principalMinor: principalMajor.trim() ? parseToMinor(principalMajor) : undefined,
      annualInterestRate: rate.trim() ? Number(rate) : undefined,
      emiMinor: parseToMinor(emiMajor),
      totalInstallments: totalInst.trim() ? Number(totalInst) : undefined,
      paidInstallments: Math.max(0, Number(paidInst) || 0),
      startDate,
      paymentDay: Math.min(31, Math.max(1, Number(paymentDay) || 1)),
      notes: notes.trim() || undefined,
      createdAt: now,
      updatedAt: now,
    };

    const parsed = loanSchema.safeParse(payload);
    if (!parsed.success) {
      setError(parsed.error.issues[0]?.message ?? 'Invalid loan parameters.');
      return;
    }

    await db.loans.put(parsed.data);
    setModalOpen(false);
    setName('');
    setLender('');
    setPrincipalMajor('');
    setRate('');
    setEmiMajor('');
    setTotalInst('');
    setPaidInst('0');
    setNotes('');
    setError('');
    pushToast({ title: 'Loan record added', variant: 'success' });
  };

  const handleRecordInstallment = async (loan: Loan) => {
    const now = new Date().toISOString();
    const nextPaid = loan.paidInstallments + 1;
    await db.loans.update(loan.id, {
      paidInstallments: nextPaid,
      updatedAt: now,
    });
    await db.loanPayments.put({
      id: generateId(),
      loanId: loan.id,
      amountMinor: loan.emiMinor,
      paymentDate: today,
      notes: `Installment #${nextPaid}`,
      createdAt: now,
    });
    pushToast({
      title: `Recorded EMI #${nextPaid} for ${loan.name}`,
      variant: 'success',
    });
  };

  const handleDeleteLoan = async (id: string) => {
    await db.loanPayments.where('loanId').equals(id).delete();
    await db.loans.delete(id);
    pushToast({ title: 'Loan deleted', variant: 'default' });
  };

  return (
    <div>
      <PageHeader
        title="EMI & Debt Management"
        subtitle="Track loan installments, payment schedules, and extra repayment savings without fabricated math."
        actions={
          <Button size="sm" onClick={() => setModalOpen(true)}>
            <Plus className="h-3.5 w-3.5" /> Add Loan / EMI
          </Button>
        }
      />

      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4 mb-6">
        <KpiCard
          label="Monthly EMI Obligation"
          value={formatMoney(totalMonthlyEmiMinor, prefs.currency)}
          subtext={`${loans.length} tracked loan(s)`}
          tone="warning"
          icon={<CreditCard className="h-4 w-4" />}
        />
        <KpiCard
          label="Known Outstanding Principal"
          value={
            knownOutstandingMinor !== null
              ? formatMoney(knownOutstandingMinor, prefs.currency)
              : 'Incomplete Data'
          }
          subtext={
            analyses.some((a) => !a.hasCompleteAmortizationData)
              ? 'Excludes loans missing principal/rate/tenure'
              : 'Across all loans'
          }
        />
        <KpiCard
          label="Recorded Payments"
          value={String(loanPayments.length)}
          subtext="Logged installment history entries"
        />
      </div>

      {analyses.length === 0 ? (
        <EmptyState
          icon={<CreditCard className="h-5 w-5" />}
          title="No EMI or loan records"
          description="Add any education, gadget, vehicle, or personal loan to monitor due dates and payoff dates."
          action={<Button onClick={() => setModalOpen(true)}>Add First Loan</Button>}
        />
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-3 gap-5">
          <div className="lg:col-span-2 space-y-4">
            {analyses.map((a) => {
              const pct =
                a.loan.totalInstallments && a.loan.totalInstallments > 0
                  ? Math.min(100, Math.round((a.loan.paidInstallments / a.loan.totalInstallments) * 100))
                  : 0;
              const isCompleted =
                a.remainingInstallments !== null && a.remainingInstallments === 0;
              return (
                <Card key={a.loan.id}>
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div>
                      <div className="flex items-center gap-2">
                        <h3 className="text-sm font-semibold text-[var(--text-primary)]">
                          {a.loan.name}
                        </h3>
                        {a.loan.lender && <Badge variant="neutral">{a.loan.lender}</Badge>}
                        {isCompleted && <Badge variant="success">Paid Off</Badge>}
                      </div>
                      <div className="mt-1 text-xs text-[var(--text-muted)]">
                        EMI: <strong className="font-mono-num text-[var(--text-primary)]">{formatMoney(a.loan.emiMinor, prefs.currency)}</strong> · Due on day {a.loan.paymentDay} each month
                      </div>
                    </div>
                    <div className="flex items-center gap-2">
                      {!isCompleted && (
                        <Button
                          size="sm"
                          variant="secondary"
                          onClick={() => handleRecordInstallment(a.loan)}
                        >
                          <CheckCircle2 className="h-3.5 w-3.5 text-[var(--success)]" /> Log Payment
                        </Button>
                      )}
                      <button
                        type="button"
                        onClick={() => handleDeleteLoan(a.loan.id)}
                        className="rounded p-1.5 text-[var(--text-muted)] hover:bg-[var(--danger-soft)] hover:text-[var(--danger)] cursor-pointer"
                        aria-label={`Delete ${a.loan.name}`}
                      >
                        <Trash2 className="h-3.5 w-3.5" />
                      </button>
                    </div>
                  </div>

                  {a.loan.totalInstallments !== undefined && (
                    <div className="mt-4 space-y-1.5">
                      <div className="flex justify-between text-xs">
                        <span>
                          {a.loan.paidInstallments} / {a.loan.totalInstallments} installments paid
                        </span>
                        <span className="font-mono-num">{pct}%</span>
                      </div>
                      <ProgressBar value={pct} color="var(--accent)" />
                    </div>
                  )}

                  <div className="mt-4 grid grid-cols-2 sm:grid-cols-4 gap-3 text-xs border-t border-[var(--border-subtle)] pt-3">
                    <div>
                      <div className="text-[11px] text-[var(--text-muted)]">Remaining EMIs</div>
                      <div className="font-mono-num font-medium">
                        {a.remainingInstallments !== null ? a.remainingInstallments : 'Unknown'}
                      </div>
                    </div>
                    <div>
                      <div className="text-[11px] text-[var(--text-muted)]">Completion Month</div>
                      <div className="font-mono-num font-medium">
                        {a.estimatedCompletionMonth ?? 'Unknown'}
                      </div>
                    </div>
                    <div>
                      <div className="text-[11px] text-[var(--text-muted)]">Interest Rate</div>
                      <div className="font-mono-num font-medium">
                        {a.loan.annualInterestRate !== undefined ? `${a.loan.annualInterestRate}% p.a.` : 'Not provided'}
                      </div>
                    </div>
                    <div>
                      <div className="text-[11px] text-[var(--text-muted)]">Outstanding Principal</div>
                      <div className="font-mono-num font-medium">
                        {a.outstandingPrincipalMinor !== null
                          ? formatMoney(a.outstandingPrincipalMinor, prefs.currency)
                          : 'Unavailable'}
                      </div>
                    </div>
                  </div>

                  {!a.hasCompleteAmortizationData && (
                    <div className="mt-3 flex items-start gap-2 rounded-lg bg-[var(--bg-elevated)] px-3 py-2 text-[11px] text-[var(--text-secondary)]">
                      <Info className="h-3.5 w-3.5 text-[var(--warning)] shrink-0 mt-0.5" />
                      <span>{a.dataCompletenessNote}</span>
                    </div>
                  )}
                </Card>
              );
            })}
          </div>

          <div className="space-y-4">
            <Card>
              <CardHeader
                title="Extra Repayment Calculator"
                subtitle="Explore faster debt payoff without altering records"
                action={<Calculator className="h-4 w-4 text-[var(--accent)]" />}
              />
              {selectedCalcLoan && (
                <div className="space-y-3">
                  <Field label="Select Loan">
                    <Select
                      value={selectedCalcLoan.id}
                      onChange={(e) => setCalcLoanId(e.target.value)}
                    >
                      {loans.map((l) => (
                        <option key={l.id} value={l.id}>
                          {l.name}
                        </option>
                      ))}
                    </Select>
                  </Field>
                  <Field label={`Extra Monthly Prepayment (${prefs.currency})`}>
                    <Input
                      type="number"
                      min="0"
                      step="100"
                      value={extraMonthlyMajor}
                      onChange={(e) => setExtraMonthlyMajor(e.target.value)}
                    />
                  </Field>

                  {extraSim && extraSim.canSimulate ? (
                    <div className="rounded-lg bg-[var(--bg-elevated)] p-3 space-y-2 text-xs">
                      <div className="flex justify-between">
                        <span className="text-[var(--text-muted)]">Baseline Remaining</span>
                        <span className="font-mono-num">{extraSim.baselineMonths} months</span>
                      </div>
                      <div className="flex justify-between">
                        <span className="text-[var(--text-muted)]">With Extra Payment</span>
                        <span className="font-mono-num text-[var(--success)] font-semibold">
                          {extraSim.newMonths} months
                        </span>
                      </div>
                      <div className="flex justify-between border-t border-[var(--border-subtle)] pt-2">
                        <span className="text-[var(--text-muted)]">Time Saved</span>
                        <Badge variant="success">{extraSim.monthsSaved} months faster</Badge>
                      </div>
                      <div className="flex justify-between">
                        <span className="text-[var(--text-muted)]">Interest Saved</span>
                        <span className="font-mono-num font-semibold text-[var(--success)]">
                          {formatMoney(extraSim.interestSavedMinor, prefs.currency)}
                        </span>
                      </div>
                    </div>
                  ) : (
                    <div className="rounded-lg bg-[var(--bg-elevated)] p-3 text-xs text-[var(--text-secondary)]">
                      {extraSim?.reasonIfUnavailable}
                    </div>
                  )}
                </div>
              )}
            </Card>

            <Card>
              <CardHeader
                title="Upcoming Payment Calendar"
                subtitle="Monthly due day schedule"
              />
              <ul className="space-y-2 text-xs">
                {[...loans]
                  .sort((a, b) => a.paymentDay - b.paymentDay)
                  .map((l) => (
                    <li
                      key={l.id}
                      className="flex items-center justify-between rounded-lg bg-[var(--bg-elevated)] px-3 py-2"
                    >
                      <div>
                        <div className="font-medium">{l.name}</div>
                        <div className="text-[11px] text-[var(--text-muted)]">
                          Day {l.paymentDay} of month
                        </div>
                      </div>
                      <span className="font-mono-num font-semibold">
                        {formatMoney(l.emiMinor, prefs.currency)}
                      </span>
                    </li>
                  ))}
              </ul>
            </Card>
          </div>
        </div>
      )}

      <Modal
        open={modalOpen}
        onClose={() => setModalOpen(false)}
        title="Add Loan / EMI"
        description="Leave principal, interest rate, or tenure blank if unknown—LIFE OS will never invent missing numbers."
      >
        <form onSubmit={handleSaveLoan} className="space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label="Loan Name">
              <Input
                required
                placeholder="e.g. Education Loan"
                value={name}
                onChange={(e) => setName(e.target.value)}
              />
            </Field>
            <Field label="Lender (Optional)">
              <Input
                placeholder="e.g. SBI, Axis Bank"
                value={lender}
                onChange={(e) => setLender(e.target.value)}
              />
            </Field>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <Field label={`Monthly EMI (${prefs.currency})`}>
              <Input
                type="number"
                min="1"
                step="0.01"
                required
                value={emiMajor}
                onChange={(e) => setEmiMajor(e.target.value)}
              />
            </Field>
            <Field label="Payment Day (1-31)">
              <Input
                type="number"
                min="1"
                max="31"
                required
                value={paymentDay}
                onChange={(e) => setPaymentDay(e.target.value)}
              />
            </Field>
            <Field label="Start Date">
              <Input
                type="date"
                required
                value={startDate}
                onChange={(e) => setStartDate(e.target.value)}
              />
            </Field>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <Field label={`Principal (Optional)`}>
              <Input
                type="number"
                min="1"
                step="0.01"
                placeholder="e.g. 300000"
                value={principalMajor}
                onChange={(e) => setPrincipalMajor(e.target.value)}
              />
            </Field>
            <Field label="Interest % p.a. (Opt.)">
              <Input
                type="number"
                min="0"
                max="100"
                step="0.05"
                placeholder="e.g. 9.25"
                value={rate}
                onChange={(e) => setRate(e.target.value)}
              />
            </Field>
            <Field label="Total Tenure Months">
              <Input
                type="number"
                min="1"
                max="600"
                placeholder="e.g. 36"
                value={totalInst}
                onChange={(e) => setTotalInst(e.target.value)}
              />
            </Field>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label="Installments Already Paid">
              <Input
                type="number"
                min="0"
                value={paidInst}
                onChange={(e) => setPaidInst(e.target.value)}
              />
            </Field>
            <Field label="Notes (Optional)">
              <Input value={notes} onChange={(e) => setNotes(e.target.value)} />
            </Field>
          </div>

          {activeAccounts.length === 0 && (
            <p className="text-[11px] text-[var(--text-muted)]">
              Tip: Add bank accounts under Finance → Accounts to keep complete cash-flow records.
            </p>
          )}
          {error && <p className="text-xs text-[var(--danger)]">{error}</p>}

          <div className="flex justify-end gap-2 pt-2">
            <Button variant="ghost" onClick={() => setModalOpen(false)}>
              Cancel
            </Button>
            <Button type="submit">Save Loan</Button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
