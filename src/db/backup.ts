import { backupEnvelopeSchema, type BackupEnvelope } from '@/types/schemas';
import { createDefaultPreferences, db } from './database';

export async function exportFullBackup(): Promise<BackupEnvelope> {
  const [
    preferences,
    accounts,
    transactions,
    budgets,
    loans,
    loanPayments,
    savingsGoals,
    savingsContributions,
    subjects,
    learningNodes,
    studySessions,
    codingItems,
    projects,
    habits,
    habitLogs,
    goals,
    journalEntries,
    tasks,
    workDays,
    workSettings,
  ] = await Promise.all([
    db.preferences.toArray(),
    db.accounts.toArray(),
    db.transactions.toArray(),
    db.budgets.toArray(),
    db.loans.toArray(),
    db.loanPayments.toArray(),
    db.savingsGoals.toArray(),
    db.savingsContributions.toArray(),
    db.subjects.toArray(),
    db.learningNodes.toArray(),
    db.studySessions.toArray(),
    db.codingItems.toArray(),
    db.projects.toArray(),
    db.habits.toArray(),
    db.habitLogs.toArray(),
    db.goals.toArray(),
    db.journalEntries.toArray(),
    db.tasks.toArray(),
    db.workDays.toArray(),
    db.workSettings.toArray(),
  ]);

  return {
    schemaVersion: 1,
    app: 'LIFE_OS',
    exportedAt: new Date().toISOString(),
    data: {
      preferences: preferences as unknown as Record<string, unknown>[],
      accounts,
      transactions,
      budgets,
      loans,
      loanPayments: loanPayments as unknown as Record<string, unknown>[],
      savingsGoals,
      savingsContributions: savingsContributions as unknown as Record<string, unknown>[],
      subjects: subjects as unknown as Record<string, unknown>[],
      learningNodes: learningNodes as unknown as Record<string, unknown>[],
      studySessions: studySessions as unknown as Record<string, unknown>[],
      codingItems: codingItems as unknown as Record<string, unknown>[],
      projects: projects as unknown as Record<string, unknown>[],
      habits: habits as unknown as Record<string, unknown>[],
      habitLogs: habitLogs as unknown as Record<string, unknown>[],
      goals: goals as unknown as Record<string, unknown>[],
      journalEntries: journalEntries as unknown as Record<string, unknown>[],
      tasks,
      workDays,
      workSettings,
    },
  };
}

export function validateBackupJson(rawJson: string): {
  valid: boolean;
  envelope?: BackupEnvelope;
  error?: string;
} {
  try {
    const parsed = JSON.parse(rawJson);
    const res = backupEnvelopeSchema.safeParse(parsed);
    if (!res.success) {
      const firstIssue = res.error.issues[0];
      return {
        valid: false,
        error: firstIssue
          ? `${firstIssue.path.join('.')}: ${firstIssue.message}`
          : 'Invalid LIFE OS backup format.',
      };
    }
    return { valid: true, envelope: res.data };
  } catch (err) {
    return {
      valid: false,
      error: err instanceof Error ? err.message : 'Failed to parse JSON file.',
    };
  }
}

export async function restoreFullBackup(envelope: BackupEnvelope): Promise<void> {
  const d = envelope.data;
  await db.transaction(
    'rw',
    [
      db.preferences,
      db.accounts,
      db.transactions,
      db.budgets,
      db.loans,
      db.loanPayments,
      db.savingsGoals,
      db.savingsContributions,
      db.subjects,
      db.learningNodes,
      db.studySessions,
      db.codingItems,
      db.projects,
      db.habits,
      db.habitLogs,
      db.goals,
      db.journalEntries,
      db.tasks,
      db.workDays,
      db.workSettings,
    ],
    async () => {
      await Promise.all([
        db.preferences.clear(),
        db.accounts.clear(),
        db.transactions.clear(),
        db.budgets.clear(),
        db.loans.clear(),
        db.loanPayments.clear(),
        db.savingsGoals.clear(),
        db.savingsContributions.clear(),
        db.subjects.clear(),
        db.learningNodes.clear(),
        db.studySessions.clear(),
        db.codingItems.clear(),
        db.projects.clear(),
        db.habits.clear(),
        db.habitLogs.clear(),
        db.goals.clear(),
        db.journalEntries.clear(),
        db.tasks.clear(),
        db.workDays.clear(),
        db.workSettings.clear(),
      ]);

      if (d.preferences && d.preferences.length > 0) {
        await db.preferences.bulkPut(d.preferences as never[]);
      } else {
        await db.preferences.put({ ...createDefaultPreferences(), onboardingCompleted: true });
      }
      if (d.accounts.length) await db.accounts.bulkPut(d.accounts);
      if (d.transactions.length) await db.transactions.bulkPut(d.transactions);
      if (d.budgets.length) await db.budgets.bulkPut(d.budgets);
      if (d.loans.length) await db.loans.bulkPut(d.loans);
      if (d.loanPayments.length) await db.loanPayments.bulkPut(d.loanPayments as never[]);
      if (d.savingsGoals.length) await db.savingsGoals.bulkPut(d.savingsGoals);
      if (d.savingsContributions.length)
        await db.savingsContributions.bulkPut(d.savingsContributions as never[]);
      if (d.subjects.length) await db.subjects.bulkPut(d.subjects as never[]);
      if (d.learningNodes.length) await db.learningNodes.bulkPut(d.learningNodes as never[]);
      if (d.studySessions.length) await db.studySessions.bulkPut(d.studySessions as never[]);
      if (d.codingItems.length) await db.codingItems.bulkPut(d.codingItems as never[]);
      if (d.projects.length) await db.projects.bulkPut(d.projects as never[]);
      if (d.habits.length) await db.habits.bulkPut(d.habits as never[]);
      if (d.habitLogs.length) await db.habitLogs.bulkPut(d.habitLogs as never[]);
      if (d.goals.length) await db.goals.bulkPut(d.goals as never[]);
      if (d.journalEntries.length) await db.journalEntries.bulkPut(d.journalEntries as never[]);
      if (d.tasks.length) await db.tasks.bulkPut(d.tasks);
      if (d.workDays.length) await db.workDays.bulkPut(d.workDays);
      if (d.workSettings.length) await db.workSettings.bulkPut(d.workSettings);
    },
  );
}

export async function wipeAllData(): Promise<void> {
  await db.transaction('rw', db.tables, async () => {
    await Promise.all(db.tables.map((t) => t.clear()));
    await db.preferences.put(createDefaultPreferences());
  });
}
