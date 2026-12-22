import { directAndroid } from '@/lib/androidTimers';
import type { LucideIcon } from 'lucide-react';
import {
  Activity,
  ArrowLeftRight,
  BarChart3,
  BookOpen,
  Briefcase,
  Calendar,
  CalendarCheck,
  CalendarRange,
  CheckSquare,
  Code2,
  Compass,
  CreditCard,
  Database,
  FileSpreadsheet,
  FolderKanban,
  Gauge,
  Landmark,
  Layers,
  NotebookPen,
  PiggyBank,
  Settings,
  ShieldCheck,
  SlidersHorizontal,
  Target,
  Timer,
  Wallet,
} from 'lucide-react';

export interface NavItem {
  label: string;
  path: string;
  icon: LucideIcon;
  keywords?: string[];
}

export interface NavSection {
  title: string;
  items: NavItem[];
}

export const NAV_SECTIONS: NavSection[] = [
  {
    title: 'OVERVIEW',
    items: [
      {
        label: 'Mission Control',
        path: '/',
        icon: Gauge,
        keywords: ['dashboard', 'home', 'overview'],
      },
    ],
  },
  {
    title: 'FINANCE',
    items: [
      {
        label: 'Financial Overview',
        path: '/finance/overview',
        icon: Wallet,
        keywords: ['money', 'wealth', 'net worth'],
      },
      {
        label: 'Transactions',
        path: '/finance/transactions',
        icon: ArrowLeftRight,
        keywords: ['income', 'expense', 'csv', 'ledger'],
      },
      {
        label: 'Accounts',
        path: '/finance/accounts',
        icon: Landmark,
        keywords: ['bank', 'cash', 'transfer'],
      },
      {
        label: 'Budgets',
        path: '/finance/budgets',
        icon: Layers,
        keywords: ['limit', 'allowance', 'spending'],
      },
      {
        label: 'EMI and Debt',
        path: '/finance/emi-debt',
        icon: CreditCard,
        keywords: ['loan', 'installment', 'repayment'],
      },
      {
        label: 'Savings Goals',
        path: '/finance/savings',
        icon: PiggyBank,
        keywords: ['emergency fund', 'target'],
      },
      {
        label: 'Financial Analytics',
        path: '/finance/analytics',
        icon: BarChart3,
        keywords: ['charts', 'cash flow', 'savings rate'],
      },
      {
        label: 'What-if Simulator',
        path: '/finance/simulator',
        icon: SlidersHorizontal,
        keywords: ['projection', 'sandbox', 'forecast'],
      },
    ],
  },
  {
    title: 'GROWTH',
    items: [
      {
        label: 'Learning Centre',
        path: '/growth/learning',
        icon: BookOpen,
        keywords: ['subjects', 'topics', 'roadmap'],
      },
      {
        label: 'Study Timer',
        path: '/growth/timer',
        icon: Timer,
        keywords: ['pomodoro', 'stopwatch', 'focus'],
      },
      ...(directAndroid ? [{
        label: 'Feed blocker',
        path: '/growth/feeds',
        icon: ShieldCheck,
        keywords: ['instagram', 'reels', 'youtube', 'shorts', 'snapchat', 'websites', 'protection', 'focus', 'accessibility'],
      }] : []),
      {
        label: 'Coding Tracker',
        path: '/growth/coding',
        icon: Code2,
        keywords: ['languages', 'courses', 'skills'],
      },
      {
        label: 'Projects',
        path: '/growth/projects',
        icon: FolderKanban,
        keywords: ['kanban', 'portfolio', 'github'],
      },
      {
        label: 'Habits',
        path: '/growth/habits',
        icon: Activity,
        keywords: ['streaks', 'heatmap', 'consistency'],
      },
      {
        label: 'Life Goals',
        path: '/growth/goals',
        icon: Target,
        keywords: ['roadmap', 'milestones'],
      },
      {
        label: 'Journal',
        path: '/growth/journal',
        icon: NotebookPen,
        keywords: ['reflection', 'gratitude', 'diary'],
      },
    ],
  },
  {
    title: 'PLANNING',
    items: [
      {
        label: 'Daily Planner',
        path: '/planning/daily',
        icon: CheckSquare,
        keywords: ['tasks', 'time block', 'overnight'],
      },
      {
        label: 'Calendar',
        path: '/planning/calendar',
        icon: Calendar,
        keywords: ['schedule', 'month', 'deadlines'],
      },
      {
        label: 'Work & Pay',
        path: '/work',
        icon: Briefcase,
        keywords: ['salary', 'attendance', 'shift', 'leave', 'wages'],
      },
      {
        label: 'Weekly Review',
        path: '/planning/weekly-review',
        icon: CalendarCheck,
        keywords: ['summary', 'report'],
      },
      {
        label: 'Monthly Review',
        path: '/planning/monthly-review',
        icon: CalendarRange,
        keywords: ['summary', 'report', 'export'],
      },
    ],
  },
  {
    title: 'SYSTEM',
    items: [
      {
        label: 'Settings',
        path: '/system/settings',
        icon: Settings,
        keywords: ['account','phone','devices','sync','location','notifications','preferences', 'theme', 'currency', 'timezone'],
      },
      {
        label: 'Data and Backups',
        path: '/system/backups',
        icon: Database,
        keywords: ['export', 'import', 'json', 'demo'],
      },
    ],
  },
];

export const ALL_NAV_ITEMS: NavItem[] = NAV_SECTIONS.flatMap((s) => s.items);

export { Compass, FileSpreadsheet };
