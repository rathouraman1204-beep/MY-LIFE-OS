export const CLOUD_URL = process.env.SUPABASE_URL || "https://iojbotrxgvonymwefhtq.supabase.co";
export const CLOUD_ANON_KEY = process.env.SUPABASE_ANON_KEY || "";

export const SYNCED_TABLES = [
  "preferences",
  "accounts",
  "transactions",
  "budgets",
  "loans",
  "loanPayments",
  "savingsGoals",
  "savingsContributions",
  "subjects",
  "learningNodes",
  "studySessions",
  "codingItems",
  "projects",
  "habits",
  "habitLogs",
  "goals",
  "journalEntries",
  "tasks",
  "workDays",
  "workSettings",
] as const;

export type SyncRow = {
  user_id: string;
  table_name: string;
  record_id: string;
  payload: Record<string, unknown>;
  updated_at: string;
  deleted_at: string | null;
  server_seq: number;
};

export async function cloudFetch(path: string, token: string | null, init: RequestInit = {}) {
  if (!CLOUD_ANON_KEY) {
    throw new Error("SUPABASE_ANON_KEY is not configured on the server.");
  }
  const headers = new Headers(init.headers);
  headers.set("apikey", CLOUD_ANON_KEY);
  headers.set("Authorization", `Bearer ${token || CLOUD_ANON_KEY}`);
  headers.set("Accept", "application/json");
  if (init.body && !headers.has("Content-Type")) headers.set("Content-Type", "application/json");
  return fetch(`${CLOUD_URL}${path}`, { ...init, headers, cache: "no-store" });
}
