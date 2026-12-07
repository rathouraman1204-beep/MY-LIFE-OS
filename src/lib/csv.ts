import type { Transaction } from '@/types/domain';
import { parseToMinor } from './money';
import { generateId } from './utils';

export function buildImportHash(
  date: string,
  amountMinor: number,
  accountId: string,
  description: string,
): string {
  return `${date}|${amountMinor}|${accountId}|${description.trim().toLowerCase()}`;
}

export function exportTransactionsToCsv(
  transactions: Transaction[],
  accountNames: Map<string, string>,
): string {
  const headers = [
    'Date',
    'Type',
    'Description',
    'Category',
    'Amount',
    'Account',
    'ToAccount',
    'Essentiality',
    'Notes',
  ];

  const escapeCell = (val: string) => {
    if (val.includes(',') || val.includes('"') || val.includes('\n')) {
      return `"${val.replace(/"/g, '""')}"`;
    }
    return val;
  };

  const rows = transactions.map((tx) => [
    tx.date,
    tx.type,
    tx.description,
    tx.category,
    (tx.amountMinor / 100).toFixed(2),
    accountNames.get(tx.accountId) ?? tx.accountId,
    tx.toAccountId ? (accountNames.get(tx.toAccountId) ?? tx.toAccountId) : '',
    tx.essentiality ?? '',
    tx.notes ?? '',
  ]);

  return [headers, ...rows].map((row) => row.map(escapeCell).join(',')).join('\n');
}

export interface ParsedCsvRow {
  lineNumber: number;
  date: string;
  type: 'income' | 'expense';
  description: string;
  category: string;
  amountMinor: number;
  essentiality: 'essential' | 'discretionary';
  notes?: string;
}

export interface CsvImportResult {
  validRows: ParsedCsvRow[];
  errors: string[];
}

function splitCsvLine(line: string): string[] {
  const result: string[] = [];
  let current = '';
  let inQuotes = false;

  for (let i = 0; i < line.length; i++) {
    const ch = line[i]!;
    if (ch === '"') {
      if (inQuotes && line[i + 1] === '"') {
        current += '"';
        i++;
      } else {
        inQuotes = !inQuotes;
      }
    } else if (ch === ',' && !inQuotes) {
      result.push(current.trim());
      current = '';
    } else {
      current += ch;
    }
  }
  result.push(current.trim());
  return result;
}

/**
 * Parses CSV text with columns: Date, Type, Description, Category, Amount [, Essentiality, Notes]
 * Validates ISO dates, positive numeric amounts, and transaction types.
 */
export function parseTransactionsCsv(csvText: string): CsvImportResult {
  const lines = csvText
    .split(/\r?\n/)
    .map((l) => l.trim())
    .filter((l) => l.length > 0);

  if (lines.length === 0) {
    return { validRows: [], errors: ['CSV file is empty.'] };
  }

  const headerCells = splitCsvLine(lines[0]!).map((h) => h.toLowerCase());
  const dateIdx = headerCells.indexOf('date');
  const typeIdx = headerCells.indexOf('type');
  const descIdx = headerCells.indexOf('description');
  const catIdx = headerCells.indexOf('category');
  const amtIdx = headerCells.indexOf('amount');
  const essIdx = headerCells.indexOf('essentiality');
  const notesIdx = headerCells.indexOf('notes');

  if (dateIdx === -1 || descIdx === -1 || amtIdx === -1) {
    return {
      validRows: [],
      errors: ['CSV must include at least Date, Description, and Amount columns.'],
    };
  }

  const validRows: ParsedCsvRow[] = [];
  const errors: string[] = [];

  for (let i = 1; i < lines.length; i++) {
    const cells = splitCsvLine(lines[i]!);
    const lineNum = i + 1;
    const rawDate = cells[dateIdx] ?? '';
    if (!/^\d{4}-\d{2}-\d{2}$/.test(rawDate)) {
      errors.push(`Line ${lineNum}: Invalid date "${rawDate}" (expected YYYY-MM-DD).`);
      continue;
    }

    const description = cells[descIdx] ?? '';
    if (!description) {
      errors.push(`Line ${lineNum}: Description is required.`);
      continue;
    }

    const amountMinor = Math.abs(parseToMinor(cells[amtIdx] ?? '0'));
    if (amountMinor <= 0) {
      errors.push(`Line ${lineNum}: Amount must be greater than zero.`);
      continue;
    }

    const rawType = (typeIdx >= 0 ? cells[typeIdx] : 'expense')?.toLowerCase();
    const type: 'income' | 'expense' = rawType === 'income' ? 'income' : 'expense';
    const category = (catIdx >= 0 ? cells[catIdx] : '') || (type === 'income' ? 'Other' : 'General');
    const rawEss = (essIdx >= 0 ? cells[essIdx] : '')?.toLowerCase();
    const essentiality: 'essential' | 'discretionary' =
      rawEss === 'discretionary' ? 'discretionary' : 'essential';
    const notes = notesIdx >= 0 ? cells[notesIdx] : undefined;

    validRows.push({
      lineNumber: lineNum,
      date: rawDate,
      type,
      description,
      category,
      amountMinor,
      essentiality,
      notes: notes || undefined,
    });
  }

  return { validRows, errors };
}

export function buildTransactionsFromCsvRows(
  rows: ParsedCsvRow[],
  accountId: string,
  existingHashes: Set<string>,
): { transactions: Transaction[]; skippedDuplicates: number } {
  const now = new Date().toISOString();
  const transactions: Transaction[] = [];
  let skippedDuplicates = 0;

  for (const row of rows) {
    const hash = buildImportHash(row.date, row.amountMinor, accountId, row.description);
    if (existingHashes.has(hash)) {
      skippedDuplicates++;
      continue;
    }
    existingHashes.add(hash);
    transactions.push({
      id: generateId(),
      type: row.type,
      amountMinor: row.amountMinor,
      accountId,
      category: row.category,
      essentiality: row.type === 'expense' ? row.essentiality : undefined,
      incomeSource: row.type === 'income' ? 'other' : undefined,
      incomeStatus: row.type === 'income' ? 'received' : undefined,
      date: row.date,
      occurredAt: `${row.date}T12:00:00.000Z`,
      description: row.description,
      notes: row.notes,
      isRecurring: false,
      recurrenceRule: 'none',
      importHash: hash,
      createdAt: now,
      updatedAt: now,
    });
  }

  return { transactions, skippedDuplicates };
}
