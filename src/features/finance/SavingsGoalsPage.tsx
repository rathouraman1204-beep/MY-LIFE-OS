import React, { useMemo, useState } from 'react';
import { PiggyBank, Plus, Trash2 } from 'lucide-react';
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
import { usePreferences, useSavingsContributions, useSavingsGoals } from '@/db/hooks';
import { addMonthsIso, todayIso } from '@/lib/dates';
import { analyzeSavingsGoal } from '@/lib/financeMath';
import { formatMoney, parseToMinor, sumMinor } from '@/lib/money';
import { generateId } from '@/lib/utils';
import { useAppStore } from '@/stores/useAppStore';
import { savingsGoalSchema } from '@/types/schemas';
import type { SavingsGoal } from '@/types/domain';

const GOAL_CATEGORIES = [
  'Emergency Fund',
  'Education & Fees',
  'Laptop & Gear',
  'Travel',
  'Business Capital',
  'Other',
];

export default function SavingsGoalsPage() {
  const prefs = usePreferences();
  const goals = useSavingsGoals();
  const contributions = useSavingsContributions();
  const pushToast = useAppStore((s) => s.pushToast);

  const today = todayIso(prefs.timezone);

  const [createOpen, setCreateOpen] = useState(false);
  const [name, setName] = useState('');
  const [category, setCategory] = useState(GOAL_CATEGORIES[0]!);
  const [targetMajor, setTargetMajor] = useState('');
  const [savedMajor, setSavedMajor] = useState('0');
  const [monthlyTargetMajor, setMonthlyTargetMajor] = useState('');
  const [targetDate, setTargetDate] = useState(addMonthsIso(today.slice(0, 7), 6) + '-01');
  const [error, setError] = useState('');

  // Contribution Modal
  const [contribGoal, setContribGoal] = useState<SavingsGoal | null>(null);
  const [contribAmount, setContribAmount] = useState('');
  const [contribDate, setContribDate] = useState(today);
  const [contribNotes, setContribNotes] = useState('');

  const projections = useMemo(
    () => goals.map((g) => analyzeSavingsGoal(g, today)),
    [goals, today],
  );

  const totalTargetMinor = sumMinor(goals.map((g) => g.targetAmountMinor));
  const totalSavedMinor = sumMinor(goals.map((g) => g.currentSavedMinor));
  const totalMonthlyTargetMinor = sumMinor(goals.map((g) => g.monthlyTargetMinor));

  const handleCreateGoal = async (e: React.FormEvent) => {
    e.preventDefault();
    const now = new Date().toISOString();
    const payload: SavingsGoal = {
      id: generateId(),
      name: name.trim(),
      category,
      targetAmountMinor: parseToMinor(targetMajor),
      currentSavedMinor: parseToMinor(savedMajor),
      monthlyTargetMinor: parseToMinor(monthlyTargetMajor),
      targetDate,
      createdAt: now,
      updatedAt: now,
    };

    const parsed = savingsGoalSchema.safeParse(payload);
    if (!parsed.success) {
      setError(parsed.error.issues[0]?.message ?? 'Invalid savings goal.');
      return;
    }

    await db.savingsGoals.put(parsed.data);
    setCreateOpen(false);
    setName('');
    setTargetMajor('');
    setSavedMajor('0');
    setMonthlyTargetMajor('');
    setError('');
    pushToast({ title: 'Savings goal created', variant: 'success' });
  };

  const handleAddContribution = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!contribGoal) return;
    const amt = parseToMinor(contribAmount);
    if (amt <= 0) return;
    const now = new Date().toISOString();

    await db.savingsContributions.put({
      id: generateId(),
      goalId: contribGoal.id,
      amountMinor: amt,
      date: contribDate,
      notes: contribNotes.trim() || undefined,
      createdAt: now,
    });
    await db.savingsGoals.update(contribGoal.id, {
      currentSavedMinor: contribGoal.currentSavedMinor + amt,
      updatedAt: now,
    });
    setContribGoal(null);
    setContribAmount('');
    setContribNotes('');
    pushToast({ title: 'Contribution recorded', variant: 'success' });
  };

  const handleDeleteGoal = async (id: string) => {
    await db.savingsContributions.where('goalId').equals(id).delete();
    await db.savingsGoals.delete(id);
    pushToast({ title: 'Savings goal deleted', variant: 'default' });
  };

  const goalNameMap = useMemo(
    () => new Map(goals.map((g) => [g.id, g.name])),
    [goals],
  );

  return (
    <div>
      <PageHeader
        title="Savings Goals"
        subtitle="Plan emergency reserves, education funds, hardware upgrades, and long-term milestones."
        actions={
          <Button size="sm" onClick={() => setCreateOpen(true)}>
            <Plus className="h-3.5 w-3.5" /> New Savings Goal
          </Button>
        }
      />

      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4 mb-6">
        <KpiCard
          label="Total Saved"
          value={formatMoney(totalSavedMinor, prefs.currency)}
          subtext={`Across ${goals.length} savings goals`}
          tone="success"
          icon={<PiggyBank className="h-4 w-4" />}
        />
        <KpiCard
          label="Combined Target"
          value={formatMoney(totalTargetMinor, prefs.currency)}
          subtext={`Remaining: ${formatMoney(Math.max(0, totalTargetMinor - totalSavedMinor), prefs.currency)}`}
        />
        <KpiCard
          label="Planned Monthly Savings"
          value={formatMoney(totalMonthlyTargetMinor, prefs.currency)}
          subtext="Sum of monthly goal targets"
          tone="accent"
        />
      </div>

      {projections.length === 0 ? (
        <EmptyState
          icon={<PiggyBank className="h-5 w-5" />}
          title="No savings goals yet"
          description="Create dedicated goals like an Emergency Fund, College Fees, or Laptop Upgrade."
          action={<Button onClick={() => setCreateOpen(true)}>Create First Goal</Button>}
        />
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4 mb-6">
          {projections.map((p) => (
            <Card key={p.goal.id}>
              <div className="flex items-start justify-between gap-2">
                <div>
                  <div className="flex items-center gap-2">
                    <h3 className="text-sm font-semibold text-[var(--text-primary)]">{p.goal.name}</h3>
                    <Badge variant={p.onTrack ? 'success' : 'warning'}>
                      {p.remainingMinor === 0 ? 'Achieved' : p.onTrack ? 'On Track' : 'Needs Boost'}
                    </Badge>
                  </div>
                  <div className="text-xs text-[var(--text-muted)] mt-0.5">
                    {p.goal.category} · Target date: {p.goal.targetDate}
                  </div>
                </div>
                <div className="flex items-center gap-1.5">
                  <Button
                    size="sm"
                    variant="secondary"
                    onClick={() => {
                      setContribGoal(p.goal);
                      setContribAmount(String(p.goal.monthlyTargetMinor / 100 || ''));
                      setContribDate(today);
                    }}
                  >
                    + Contribute
                  </Button>
                  <button
                    type="button"
                    onClick={() => handleDeleteGoal(p.goal.id)}
                    className="rounded p-1.5 text-[var(--text-muted)] hover:bg-[var(--danger-soft)] hover:text-[var(--danger)] cursor-pointer"
                    aria-label={`Delete ${p.goal.name}`}
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                  </button>
                </div>
              </div>

              <div className="mt-4 space-y-1.5">
                <div className="flex justify-between text-xs">
                  <span className="font-mono-num font-semibold">
                    {formatMoney(p.goal.currentSavedMinor, prefs.currency)} /{' '}
                    {formatMoney(p.goal.targetAmountMinor, prefs.currency)}
                  </span>
                  <span className="font-mono-num">{p.progressPercent}%</span>
                </div>
                <ProgressBar value={p.progressPercent} color="var(--success)" />
              </div>

              <div className="mt-4 grid grid-cols-3 gap-2 border-t border-[var(--border-subtle)] pt-3 text-[11px]">
                <div>
                  <div className="text-[var(--text-muted)]">Remaining</div>
                  <div className="font-mono-num font-medium">
                    {formatMoney(p.remainingMinor, prefs.currency)}
                  </div>
                </div>
                <div>
                  <div className="text-[var(--text-muted)]">Required / mo</div>
                  <div className="font-mono-num font-medium">
                    {formatMoney(p.requiredMonthlyMinor, prefs.currency)}
                  </div>
                </div>
                <div>
                  <div className="text-[var(--text-muted)]">Est. Completion</div>
                  <div className="font-mono-num font-medium">
                    {p.projectedCompletionMonth ?? 'Set pace'}
                  </div>
                </div>
              </div>
            </Card>
          ))}
        </div>
      )}

      {contributions.length > 0 && (
        <Card>
          <CardHeader title="Contribution History" subtitle="Recent deposits toward savings goals" />
          <div className="divide-y divide-[var(--border-subtle)] text-xs">
            {[...contributions]
              .sort((a, b) => (a.date < b.date ? 1 : -1))
              .slice(0, 10)
              .map((c) => (
                <div key={c.id} className="flex items-center justify-between py-2.5">
                  <div>
                    <div className="font-medium">{goalNameMap.get(c.goalId) ?? 'Goal'}</div>
                    <div className="text-[11px] text-[var(--text-muted)]">
                      {c.date}
                      {c.notes ? ` · ${c.notes}` : ''}
                    </div>
                  </div>
                  <span className="font-mono-num font-semibold text-[var(--success)]">
                    +{formatMoney(c.amountMinor, prefs.currency)}
                  </span>
                </div>
              ))}
          </div>
        </Card>
      )}

      <Modal open={createOpen} onClose={() => setCreateOpen(false)} title="Create Savings Goal">
        <form onSubmit={handleCreateGoal} className="space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label="Goal Name">
              <Input
                required
                placeholder="e.g. 6-Month Emergency Fund"
                value={name}
                onChange={(e) => setName(e.target.value)}
              />
            </Field>
            <Field label="Category">
              <Select value={category} onChange={(e) => setCategory(e.target.value)}>
                {GOAL_CATEGORIES.map((c) => (
                  <option key={c} value={c}>
                    {c}
                  </option>
                ))}
              </Select>
            </Field>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label={`Target Amount (${prefs.currency})`}>
              <Input
                type="number"
                min="1"
                step="0.01"
                required
                value={targetMajor}
                onChange={(e) => setTargetMajor(e.target.value)}
              />
            </Field>
            <Field label={`Already Saved (${prefs.currency})`}>
              <Input
                type="number"
                min="0"
                step="0.01"
                value={savedMajor}
                onChange={(e) => setSavedMajor(e.target.value)}
              />
            </Field>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label={`Monthly Contribution Target (${prefs.currency})`}>
              <Input
                type="number"
                min="0"
                step="0.01"
                required
                value={monthlyTargetMajor}
                onChange={(e) => setMonthlyTargetMajor(e.target.value)}
              />
            </Field>
            <Field label="Target Date">
              <Input
                type="date"
                required
                value={targetDate}
                onChange={(e) => setTargetDate(e.target.value)}
              />
            </Field>
          </div>

          {error && <p className="text-xs text-[var(--danger)]">{error}</p>}

          <div className="flex justify-end gap-2 pt-2">
            <Button variant="ghost" onClick={() => setCreateOpen(false)}>
              Cancel
            </Button>
            <Button type="submit">Create Goal</Button>
          </div>
        </form>
      </Modal>

      <Modal
        open={contribGoal !== null}
        onClose={() => setContribGoal(null)}
        title={`Contribute to ${contribGoal?.name ?? ''}`}
      >
        <form onSubmit={handleAddContribution} className="space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label={`Amount (${prefs.currency})`}>
              <Input
                type="number"
                min="1"
                step="0.01"
                required
                value={contribAmount}
                onChange={(e) => setContribAmount(e.target.value)}
              />
            </Field>
            <Field label="Date">
              <Input
                type="date"
                required
                value={contribDate}
                onChange={(e) => setContribDate(e.target.value)}
              />
            </Field>
          </div>
          <Field label="Notes (Optional)">
            <Input
              placeholder="e.g. Monthly allocation"
              value={contribNotes}
              onChange={(e) => setContribNotes(e.target.value)}
            />
          </Field>
          <div className="flex justify-end gap-2">
            <Button variant="ghost" onClick={() => setContribGoal(null)}>
              Cancel
            </Button>
            <Button type="submit">Save Contribution</Button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
