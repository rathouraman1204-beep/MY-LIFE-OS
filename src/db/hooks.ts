import { useLiveQuery } from 'dexie-react-hooks';
import { createDefaultPreferences, db } from './database';
import type { UserPreferences } from '@/types/domain';

export function usePreferences(): UserPreferences {
  const prefs = useLiveQuery(() => db.preferences.get('default'));
  return prefs ?? createDefaultPreferences();
}

export function useAccounts() {
  return useLiveQuery(() => db.accounts.toArray()) ?? [];
}

export function useTransactions() {
  return (
    useLiveQuery(async () => {
      const all = await db.transactions.toArray();
      return all.sort((a, b) => (a.date < b.date ? 1 : a.date > b.date ? -1 : 0));
    }) ?? []
  );
}

export function useBudgets() {
  return useLiveQuery(() => db.budgets.toArray()) ?? [];
}

export function useLoans() {
  return useLiveQuery(() => db.loans.toArray()) ?? [];
}

export function useLoanPayments() {
  return useLiveQuery(() => db.loanPayments.toArray()) ?? [];
}

export function useSavingsGoals() {
  return useLiveQuery(() => db.savingsGoals.toArray()) ?? [];
}

export function useSavingsContributions() {
  return useLiveQuery(() => db.savingsContributions.toArray()) ?? [];
}

export function useSubjects() {
  return useLiveQuery(() => db.subjects.toArray()) ?? [];
}

export function useLearningNodes() {
  return useLiveQuery(() => db.learningNodes.toArray()) ?? [];
}

export function useStudySessions() {
  return (
    useLiveQuery(async () => {
      const all = await db.studySessions.toArray();
      return all.sort((a, b) => (a.startedAt < b.startedAt ? 1 : -1));
    }) ?? []
  );
}

export function useCodingItems() {
  return useLiveQuery(() => db.codingItems.toArray()) ?? [];
}

export function useProjects() {
  return useLiveQuery(() => db.projects.toArray()) ?? [];
}

export function useHabits() {
  return useLiveQuery(() => db.habits.toArray()) ?? [];
}

export function useHabitLogs() {
  return useLiveQuery(() => db.habitLogs.toArray()) ?? [];
}

export function useGoals() {
  return useLiveQuery(() => db.goals.toArray()) ?? [];
}

export function useJournalEntries() {
  return (
    useLiveQuery(async () => {
      const all = await db.journalEntries.toArray();
      return all.sort((a, b) => (a.date < b.date ? 1 : a.date > b.date ? -1 : 0));
    }) ?? []
  );
}

export function usePlannerTasks() {
  return (
    useLiveQuery(async () => {
      const all = await db.tasks.toArray();
      return all.sort((a, b) => a.order - b.order);
    }) ?? []
  );
}
