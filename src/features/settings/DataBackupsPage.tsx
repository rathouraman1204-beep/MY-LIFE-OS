import React, { useState } from 'react';
import {
  AlertTriangle,
  Database,
  Download,
  ShieldAlert,
  Sparkles,
  Trash2,
  Upload,
} from 'lucide-react';
import {
  Badge,
  Button,
  Card,
  CardHeader,
  Field,
  Input,
  Modal,
  PageHeader,
} from '@/components/ui';
import {
  exportFullBackup,
  restoreFullBackup,
  validateBackupJson,
  wipeAllData,
} from '@/db/backup';
import { usePreferences } from '@/db/hooks';
import { clearDemoData, seedDemoData } from '@/db/seed';
import { todayIso } from '@/lib/dates';
import { useAppStore } from '@/stores/useAppStore';
import type { BackupEnvelope } from '@/types/schemas';

export default function DataBackupsPage() {
  const prefs = usePreferences();
  const pushToast = useAppStore((s) => s.pushToast);

  const [pendingRestore, setPendingRestore] = useState<BackupEnvelope | null>(null);
  const [importError, setImportError] = useState('');
  const [wipeModalOpen, setWipeModalOpen] = useState(false);
  const [wipeConfirmText, setWipeConfirmText] = useState('');

  const handleExportBackup = async () => {
    const envelope = await exportFullBackup();
    const json = JSON.stringify(envelope, null, 2);
    const blob = new Blob([json], { type: 'application/json;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `life-os-backup-${todayIso(prefs.timezone)}.json`;
    a.click();
    URL.revokeObjectURL(url);
    pushToast({ title: 'Full JSON backup exported', variant: 'success' });
  };

  const handleFileSelect = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setImportError('');
    setPendingRestore(null);
    const reader = new FileReader();
    reader.onload = () => {
      const check = validateBackupJson(String(reader.result ?? ''));
      if (!check.valid || !check.envelope) {
        setImportError(check.error ?? 'Invalid backup file.');
        return;
      }
      setPendingRestore(check.envelope);
    };
    reader.readAsText(file);
  };

  const confirmRestore = async () => {
    if (!pendingRestore) return;
    await restoreFullBackup(pendingRestore);
    setPendingRestore(null);
    pushToast({ title: 'Backup restored successfully', variant: 'success' });
  };

  const handleSeedDemo = async () => {
    await seedDemoData(prefs.timezone);
    pushToast({
      title: 'Demonstration dataset loaded',
      description: 'All sample records are tagged and removable anytime.',
      variant: 'success',
    });
  };

  const handleClearDemo = async () => {
    await clearDemoData();
    pushToast({ title: 'Demonstration data removed', variant: 'default' });
  };

  const handleWipeAll = async () => {
    if (wipeConfirmText !== 'DELETE') return;
    await wipeAllData();
    setWipeModalOpen(false);
    setWipeConfirmText('');
    pushToast({ title: 'All local data wiped cleanly', variant: 'warning' });
  };

  return (
    <div>
      <PageHeader
        title="Data, Privacy & Backups"
        subtitle="Export verified JSON snapshots, restore backups, manage demo data, or reset storage."
      />

      <div className="space-y-5 max-w-4xl">
        <Card>
          <CardHeader
            title="Local-First Privacy & Storage Architecture"
            subtitle="Important security disclosure"
            action={<Badge variant="accent"><Database className="h-3 w-3" /> IndexedDB</Badge>}
          />
          <div className="flex items-start gap-3 text-xs text-[var(--text-secondary)] leading-relaxed">
            <ShieldAlert className="h-4 w-4 text-[var(--warning)] shrink-0 mt-0.5" />
            <div className="space-y-1.5">
              <p>
                LIFE OS stores all financial records, habits, goals, study sessions, and journal entries locally inside your browser&apos;s IndexedDB. Zero telemetry, analytics, or external API calls are performed.
              </p>
              <p>
                <strong>Important:</strong> Browser-local storage is <strong>not</strong> an encrypted vault and can be deleted if you clear browser site data or uninstall the browser. Always download periodic JSON backups below.
              </p>
            </div>
          </div>
        </Card>

        <div className="grid grid-cols-1 md:grid-cols-2 gap-5">
          <Card>
            <CardHeader
              title="Export Full Backup"
              subtitle="Download a schema-validated JSON archive of all 18 stores"
            />
            <Button onClick={handleExportBackup}>
              <Download className="h-4 w-4" /> Download Backup (.json)
            </Button>
          </Card>

          <Card>
            <CardHeader
              title="Restore from Backup"
              subtitle="Validated against LIFE OS Zod schema before replacing data"
            />
            <Input type="file" accept=".json,application/json" onChange={handleFileSelect} />
            {importError && (
              <p className="mt-2 text-xs text-[var(--danger)]">{importError}</p>
            )}
            {pendingRestore && (
              <div className="mt-3 rounded-lg border border-[var(--border-strong)] bg-[var(--bg-elevated)] p-3 text-xs space-y-2">
                <div className="font-semibold text-[var(--text-primary)]">
                  Verified Backup (Exported {pendingRestore.exportedAt.slice(0, 10)})
                </div>
                <div className="text-[var(--text-secondary)]">
                  Accounts: {pendingRestore.data.accounts.length} · Transactions:{' '}
                  {pendingRestore.data.transactions.length} · Subjects:{' '}
                  {pendingRestore.data.subjects.length} · Habits:{' '}
                  {pendingRestore.data.habits.length} · Journal:{' '}
                  {pendingRestore.data.journalEntries.length}
                </div>
                <div className="flex gap-2">
                  <Button size="sm" onClick={confirmRestore}>
                    <Upload className="h-3.5 w-3.5" /> Restore & Replace Current Data
                  </Button>
                  <Button size="sm" variant="ghost" onClick={() => setPendingRestore(null)}>
                    Cancel
                  </Button>
                </div>
              </div>
            )}
          </Card>
        </div>

        <Card>
          <CardHeader
            title="Demonstration Data Mode"
            subtitle="Load realistic sample records or cleanly remove tagged demo records"
          />
          <div className="flex flex-wrap gap-3">
            <Button variant="secondary" onClick={handleSeedDemo}>
              <Sparkles className="h-4 w-4 text-[var(--accent)]" /> Load Demonstration Data
            </Button>
            {prefs.demoModeActive && (
              <Button variant="outline" onClick={handleClearDemo}>
                <Trash2 className="h-4 w-4" /> Remove Demo Data Only
              </Button>
            )}
          </div>
        </Card>

        <Card className="border-[var(--danger)]/40">
          <CardHeader
            title="Danger Zone — Delete All Local Data"
            subtitle="Permanently clears all accounts, transactions, study logs, habits, goals, and journal entries."
          />
          <Button variant="danger" onClick={() => setWipeModalOpen(true)}>
            <Trash2 className="h-4 w-4" /> Delete All Data
          </Button>
        </Card>
      </div>

      <Modal
        open={wipeModalOpen}
        onClose={() => setWipeModalOpen(false)}
        title="Confirm Complete Data Deletion"
        description="This action cannot be undone unless you exported a JSON backup first."
      >
        <div className="space-y-4">
          <div className="flex items-start gap-2 rounded-lg bg-[var(--danger-soft)] p-3 text-xs text-[var(--danger)]">
            <AlertTriangle className="h-4 w-4 shrink-0 mt-0.5" />
            <span>Every local record in IndexedDB will be permanently erased.</span>
          </div>
          <Field label='Type "DELETE" to confirm'>
            <Input
              value={wipeConfirmText}
              onChange={(e) => setWipeConfirmText(e.target.value)}
              placeholder="DELETE"
            />
          </Field>
          <div className="flex justify-end gap-2">
            <Button variant="ghost" onClick={() => setWipeModalOpen(false)}>
              Cancel
            </Button>
            <Button
              variant="danger"
              disabled={wipeConfirmText !== 'DELETE'}
              onClick={handleWipeAll}
            >
              Permanently Delete All
            </Button>
          </div>
        </div>
      </Modal>
    </div>
  );
}
