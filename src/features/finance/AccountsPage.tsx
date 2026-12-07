import React, { useMemo, useState } from 'react';
import {
  Archive,
  ArrowLeftRight,
  Landmark,
  Pencil,
  Plus,
  Trash2,
  Wallet,
} from 'lucide-react';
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
  Select,
} from '@/components/ui';
import { db } from '@/db/database';
import { useAccounts, usePreferences, useTransactions } from '@/db/hooks';
import { todayIso } from '@/lib/dates';
import { computeAccountBalances } from '@/lib/financeMath';
import { formatMoney, parseToMinor, sumMinor } from '@/lib/money';
import { generateId } from '@/lib/utils';
import { useAppStore } from '@/stores/useAppStore';
import { accountSchema, transactionSchema } from '@/types/schemas';
import type { AccountType, FinancialAccount } from '@/types/domain';

const ACCOUNT_COLORS = ['#6366F1', '#10B981', '#06B6D4', '#F59E0B', '#F43F5E', '#8B5CF6'];

export default function AccountsPage() {
  const prefs = usePreferences();
  const accounts = useAccounts();
  const transactions = useTransactions();
  const pushToast = useAppStore((s) => s.pushToast);

  const [selectedAccountId, setSelectedAccountId] = useState<string | null>(null);
  const [showArchived, setShowArchived] = useState(false);

  // Account Modal
  const [modalOpen, setModalOpen] = useState(false);
  const [editing, setEditing] = useState<FinancialAccount | null>(null);
  const [name, setName] = useState('');
  const [type, setType] = useState<AccountType>('bank');
  const [institution, setInstitution] = useState('');
  const [openingMajor, setOpeningMajor] = useState('0');
  const [color, setColor] = useState(ACCOUNT_COLORS[0]!);
  const [formError, setFormError] = useState('');

  // Transfer Modal
  const [transferOpen, setTransferOpen] = useState(false);
  const [fromId, setFromId] = useState('');
  const [toId, setToId] = useState('');
  const [transferAmount, setTransferAmount] = useState('');
  const [transferDate, setTransferDate] = useState(todayIso(prefs.timezone));
  const [transferDesc, setTransferDesc] = useState('Account Transfer');
  const [transferError, setTransferError] = useState('');

  const balances = useMemo(
    () => computeAccountBalances(accounts, transactions),
    [accounts, transactions],
  );

  const visibleBalances = useMemo(
    () => balances.filter((b) => (showArchived ? true : !b.account.isArchived)),
    [balances, showArchived],
  );

  const activeBalances = useMemo(
    () => balances.filter((b) => !b.account.isArchived),
    [balances],
  );

  const totalAssetsMinor = useMemo(
    () => sumMinor(activeBalances.filter((b) => b.balanceMinor > 0).map((b) => b.balanceMinor)),
    [activeBalances],
  );
  const totalNetMinor = useMemo(
    () => sumMinor(activeBalances.map((b) => b.balanceMinor)),
    [activeBalances],
  );

  const accountHistory = useMemo(() => {
    if (!selectedAccountId) return [];
    return transactions.filter(
      (t) => t.accountId === selectedAccountId || t.toAccountId === selectedAccountId,
    );
  }, [transactions, selectedAccountId]);

  const selectedAccount = accounts.find((a) => a.id === selectedAccountId) ?? null;

  const openCreateModal = () => {
    setEditing(null);
    setName('');
    setType('bank');
    setInstitution('');
    setOpeningMajor('0');
    setColor(ACCOUNT_COLORS[0]!);
    setFormError('');
    setModalOpen(true);
  };

  const openEditModal = (acc: FinancialAccount) => {
    setEditing(acc);
    setName(acc.name);
    setType(acc.type);
    setInstitution(acc.institution ?? '');
    setOpeningMajor(String(acc.openingBalanceMinor / 100));
    setColor(acc.color);
    setFormError('');
    setModalOpen(true);
  };

  const handleSaveAccount = async (e: React.FormEvent) => {
    e.preventDefault();
    const now = new Date().toISOString();
    const payload: FinancialAccount = {
      id: editing?.id ?? generateId(),
      name: name.trim(),
      type,
      institution: institution.trim() || undefined,
      openingBalanceMinor: parseToMinor(openingMajor),
      color,
      isArchived: editing?.isArchived ?? false,
      isDemo: editing?.isDemo,
      createdAt: editing?.createdAt ?? now,
      updatedAt: now,
    };

    const parsed = accountSchema.safeParse(payload);
    if (!parsed.success) {
      setFormError(parsed.error.issues[0]?.message ?? 'Invalid account details.');
      return;
    }

    await db.accounts.put(parsed.data);
    setModalOpen(false);
    pushToast({
      title: editing ? 'Account updated' : 'Account created',
      variant: 'success',
    });
  };

  const handleToggleArchive = async (acc: FinancialAccount) => {
    await db.accounts.update(acc.id, {
      isArchived: !acc.isArchived,
      updatedAt: new Date().toISOString(),
    });
    pushToast({
      title: acc.isArchived ? 'Account restored' : 'Account archived',
      variant: 'default',
    });
  };

  const handleDeleteAccount = async (acc: FinancialAccount) => {
    const linkedCount = transactions.filter(
      (t) => t.accountId === acc.id || t.toAccountId === acc.id,
    ).length;
    if (linkedCount > 0) {
      pushToast({
        title: 'Cannot delete account with transactions',
        description: `${linkedCount} linked transactions exist. Archive the account instead to preserve ledger integrity.`,
        variant: 'warning',
      });
      return;
    }
    await db.accounts.delete(acc.id);
    if (selectedAccountId === acc.id) setSelectedAccountId(null);
    pushToast({ title: 'Account deleted', variant: 'default' });
  };

  const openTransferModal = () => {
    const active = accounts.filter((a) => !a.isArchived);
    setFromId(active[0]?.id ?? '');
    setToId(active[1]?.id ?? '');
    setTransferAmount('');
    setTransferDate(todayIso(prefs.timezone));
    setTransferDesc('Internal Account Transfer');
    setTransferError('');
    setTransferOpen(true);
  };

  const handleTransfer = async (e: React.FormEvent) => {
    e.preventDefault();
    const now = new Date().toISOString();
    const payload = {
      id: generateId(),
      type: 'transfer' as const,
      amountMinor: parseToMinor(transferAmount),
      accountId: fromId,
      toAccountId: toId,
      category: 'Internal Transfer',
      date: transferDate,
      occurredAt: `${transferDate}T12:00:00.000Z`,
      description: transferDesc.trim() || 'Account Transfer',
      isRecurring: false,
      recurrenceRule: 'none' as const,
      createdAt: now,
      updatedAt: now,
    };

    const parsed = transactionSchema.safeParse(payload);
    if (!parsed.success) {
      setTransferError(parsed.error.issues[0]?.message ?? 'Invalid transfer details.');
      return;
    }

    await db.transactions.put(parsed.data);
    setTransferOpen(false);
    pushToast({
      title: 'Transfer recorded',
      description: 'Excluded from income and expense totals.',
      variant: 'success',
    });
  };

  return (
    <div>
      <PageHeader
        title="Financial Accounts"
        subtitle="Manage bank, cash, savings, and credit accounts with live calculated balances."
        actions={
          <>
            <Button
              size="sm"
              variant="secondary"
              disabled={activeBalances.length < 2}
              onClick={openTransferModal}
            >
              <ArrowLeftRight className="h-3.5 w-3.5" /> Transfer
            </Button>
            <Button size="sm" onClick={openCreateModal}>
              <Plus className="h-3.5 w-3.5" /> New Account
            </Button>
          </>
        }
      />

      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4 mb-6">
        <KpiCard
          label="Consolidated Net Balance"
          value={formatMoney(totalNetMinor, prefs.currency)}
          subtext={`Across ${activeBalances.length} active accounts`}
          tone={totalNetMinor >= 0 ? 'accent' : 'danger'}
          icon={<Wallet className="h-4 w-4" />}
        />
        <KpiCard
          label="Positive Liquid Balances"
          value={formatMoney(totalAssetsMinor, prefs.currency)}
          subtext="Bank + Cash + Savings"
          tone="success"
          icon={<Landmark className="h-4 w-4" />}
        />
        <KpiCard
          label="Total Recorded Transfers"
          value={String(transactions.filter((t) => t.type === 'transfer').length)}
          subtext="Excluded from spending reports"
        />
      </div>

      <div className="flex items-center justify-between mb-3">
        <h2 className="text-sm font-semibold text-[var(--text-primary)]">Your Accounts</h2>
        <label className="flex items-center gap-2 text-xs text-[var(--text-secondary)] cursor-pointer">
          <input
            type="checkbox"
            checked={showArchived}
            onChange={(e) => setShowArchived(e.target.checked)}
          />
          Show archived
        </label>
      </div>

      {visibleBalances.length === 0 ? (
        <EmptyState
          icon={<Landmark className="h-5 w-5" />}
          title="No financial accounts yet"
          description="Create your bank, cash, or savings accounts to begin tracking balances accurately."
          action={<Button onClick={openCreateModal}>Create First Account</Button>}
        />
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4 mb-6">
          {visibleBalances.map(({ account, balanceMinor, inflowsMinor, outflowsMinor }) => (
            <Card
              key={account.id}
              className="relative overflow-hidden cursor-pointer hover:border-[var(--border-strong)] transition-colors"
              onClick={() => setSelectedAccountId(account.id)}
            >
              <div
                className="absolute top-0 left-0 right-0 h-1"
                style={{ backgroundColor: account.color }}
              />
              <div className="flex items-start justify-between gap-2 pt-1">
                <div className="min-w-0">
                  <div className="flex items-center gap-2">
                    <h3 className="text-sm font-semibold text-[var(--text-primary)] truncate">
                      {account.name}
                    </h3>
                    {account.isArchived && <Badge variant="warning">Archived</Badge>}
                  </div>
                  <div className="mt-0.5 text-xs text-[var(--text-muted)] capitalize">
                    {account.type}
                    {account.institution ? ` · ${account.institution}` : ''}
                  </div>
                </div>
                <div
                  className="flex items-center gap-1"
                  onClick={(e) => e.stopPropagation()}
                >
                  <button
                    type="button"
                    onClick={() => openEditModal(account)}
                    aria-label={`Edit ${account.name}`}
                    className="rounded p-1 text-[var(--text-muted)] hover:bg-[var(--bg-elevated)] hover:text-[var(--text-primary)] cursor-pointer"
                  >
                    <Pencil className="h-3.5 w-3.5" />
                  </button>
                  <button
                    type="button"
                    onClick={() => handleToggleArchive(account)}
                    aria-label={`Archive ${account.name}`}
                    className="rounded p-1 text-[var(--text-muted)] hover:bg-[var(--bg-elevated)] hover:text-[var(--text-primary)] cursor-pointer"
                  >
                    <Archive className="h-3.5 w-3.5" />
                  </button>
                  <button
                    type="button"
                    onClick={() => handleDeleteAccount(account)}
                    aria-label={`Delete ${account.name}`}
                    className="rounded p-1 text-[var(--text-muted)] hover:bg-[var(--danger-soft)] hover:text-[var(--danger)] cursor-pointer"
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                  </button>
                </div>
              </div>

              <div className="mt-4 text-xl font-semibold tabular-nums">
                {formatMoney(balanceMinor, prefs.currency)}
              </div>

              <div className="mt-3 grid grid-cols-3 gap-2 border-t border-[var(--border-subtle)] pt-3 text-[11px]">
                <div>
                  <div className="text-[var(--text-muted)]">Opening</div>
                  <div className="font-mono-num text-[var(--text-secondary)]">
                    {formatMoney(account.openingBalanceMinor, prefs.currency)}
                  </div>
                </div>
                <div>
                  <div className="text-[var(--text-muted)]">Inflows</div>
                  <div className="font-mono-num text-[var(--success)]">
                    +{formatMoney(inflowsMinor, prefs.currency)}
                  </div>
                </div>
                <div>
                  <div className="text-[var(--text-muted)]">Outflows</div>
                  <div className="font-mono-num text-[var(--danger)]">
                    -{formatMoney(outflowsMinor, prefs.currency)}
                  </div>
                </div>
              </div>
            </Card>
          ))}
        </div>
      )}

      {selectedAccount && (
        <Card>
          <CardHeader
            title={`Account Ledger — ${selectedAccount.name}`}
            subtitle={`${accountHistory.length} transactions involving this account`}
            action={
              <Button size="sm" variant="ghost" onClick={() => setSelectedAccountId(null)}>
                Close
              </Button>
            }
          />
          {accountHistory.length === 0 ? (
            <p className="text-xs text-[var(--text-muted)]">No transactions recorded for this account yet.</p>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead className="border-b border-[var(--border-subtle)] text-[var(--text-muted)]">
                  <tr>
                    <th className="py-2 pr-3">Date</th>
                    <th className="py-2 pr-3">Description</th>
                    <th className="py-2 pr-3">Type</th>
                    <th className="py-2 text-right">Amount</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[var(--border-subtle)]">
                  {accountHistory.map((tx) => {
                    const isTransferIn =
                      tx.type === 'transfer' && tx.toAccountId === selectedAccount.id;
                    const isPositive = tx.type === 'income' || isTransferIn;
                    return (
                      <tr key={tx.id}>
                        <td className="py-2.5 pr-3 font-mono-num text-[var(--text-muted)]">{tx.date}</td>
                        <td className="py-2.5 pr-3 font-medium text-[var(--text-primary)]">{tx.description}</td>
                        <td className="py-2.5 pr-3 capitalize">
                          <Badge variant={tx.type === 'transfer' ? 'accent' : isPositive ? 'success' : 'neutral'}>
                            {tx.type === 'transfer' ? (isTransferIn ? 'transfer in' : 'transfer out') : tx.type}
                          </Badge>
                        </td>
                        <td
                          className={`py-2.5 text-right font-mono-num font-medium ${
                            isPositive ? 'text-[var(--success)]' : 'text-[var(--danger)]'
                          }`}
                        >
                          {isPositive ? '+' : '-'}
                          {formatMoney(tx.amountMinor, prefs.currency)}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          )}
        </Card>
      )}

      {/* Create / Edit Account Modal */}
      <Modal
        open={modalOpen}
        onClose={() => setModalOpen(false)}
        title={editing ? 'Edit Account' : 'Create Financial Account'}
      >
        <form onSubmit={handleSaveAccount} className="space-y-4">
          <Field label="Account Name">
            <Input
              required
              placeholder="e.g. HDFC Primary Checking"
              value={name}
              onChange={(e) => setName(e.target.value)}
            />
          </Field>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label="Account Type">
              <Select value={type} onChange={(e) => setType(e.target.value as AccountType)}>
                <option value="bank">Bank Account</option>
                <option value="cash">Cash Wallet</option>
                <option value="savings">Savings Account</option>
                <option value="credit">Credit Account</option>
                <option value="other">Other / Custom</option>
              </Select>
            </Field>

            <Field label="Institution (Optional)">
              <Input
                placeholder="e.g. HDFC, SBI"
                value={institution}
                onChange={(e) => setInstitution(e.target.value)}
              />
            </Field>
          </div>

          <Field label={`Opening Balance (${prefs.currency})`}>
            <Input
              type="number"
              step="0.01"
              value={openingMajor}
              onChange={(e) => setOpeningMajor(e.target.value)}
            />
          </Field>

          <Field label="Color Marker">
            <div className="flex gap-2 pt-1">
              {ACCOUNT_COLORS.map((c) => (
                <button
                  key={c}
                  type="button"
                  onClick={() => setColor(c)}
                  className="h-7 w-7 rounded-full border-2 cursor-pointer"
                  style={{
                    backgroundColor: c,
                    borderColor: color === c ? 'var(--text-primary)' : 'transparent',
                  }}
                />
              ))}
            </div>
          </Field>

          {formError && <p className="text-xs text-[var(--danger)]">{formError}</p>}

          <div className="flex justify-end gap-2 pt-2">
            <Button variant="ghost" onClick={() => setModalOpen(false)}>
              Cancel
            </Button>
            <Button type="submit">{editing ? 'Save Changes' : 'Create Account'}</Button>
          </div>
        </form>
      </Modal>

      {/* Transfer Modal */}
      <Modal
        open={transferOpen}
        onClose={() => setTransferOpen(false)}
        title="Transfer Between Accounts"
        description="Transfers update both account balances without affecting income or expense totals."
      >
        <form onSubmit={handleTransfer} className="space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label="From Account">
              <Select value={fromId} onChange={(e) => setFromId(e.target.value)}>
                {activeBalances.map((b) => (
                  <option key={b.account.id} value={b.account.id}>
                    {b.account.name}
                  </option>
                ))}
              </Select>
            </Field>
            <Field label="To Account">
              <Select value={toId} onChange={(e) => setToId(e.target.value)}>
                {activeBalances.map((b) => (
                  <option key={b.account.id} value={b.account.id}>
                    {b.account.name}
                  </option>
                ))}
              </Select>
            </Field>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label={`Amount (${prefs.currency})`}>
              <Input
                type="number"
                step="0.01"
                min="0.01"
                required
                placeholder="0.00"
                value={transferAmount}
                onChange={(e) => setTransferAmount(e.target.value)}
              />
            </Field>
            <Field label="Date">
              <Input
                type="date"
                required
                value={transferDate}
                onChange={(e) => setTransferDate(e.target.value)}
              />
            </Field>
          </div>

          <Field label="Description">
            <Input
              value={transferDesc}
              onChange={(e) => setTransferDesc(e.target.value)}
            />
          </Field>

          {transferError && <p className="text-xs text-[var(--danger)]">{transferError}</p>}

          <div className="flex justify-end gap-2 pt-2">
            <Button variant="ghost" onClick={() => setTransferOpen(false)}>
              Cancel
            </Button>
            <Button type="submit">Record Transfer</Button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
