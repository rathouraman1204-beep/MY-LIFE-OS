import { addDaysIso, addMonthsIso, currentMonthIso, todayIso } from '@/lib/dates';
import { generateId } from '@/lib/utils';
import { db } from './database';
import type {
  Budget,
  CodingItem,
  FinancialAccount,
  Habit,
  HabitLog,
  JournalEntry,
  LearningNode,
  LifeGoal,
  Loan,
  LoanPayment,
  PlannerTask,
  ProjectItem,
  SavingsContribution,
  SavingsGoal,
  StudySession,
  Subject,
  Transaction,
} from '@/types/domain';

export async function clearDemoData(): Promise<void> {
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
    ],
    async () => {
      await Promise.all([
        db.accounts.filter((r) => Boolean(r.isDemo)).delete(),
        db.transactions.filter((r) => Boolean(r.isDemo)).delete(),
        db.budgets.filter((r) => Boolean(r.isDemo)).delete(),
        db.loans.filter((r) => Boolean(r.isDemo)).delete(),
        db.loanPayments.filter((r) => Boolean(r.isDemo)).delete(),
        db.savingsGoals.filter((r) => Boolean(r.isDemo)).delete(),
        db.savingsContributions.filter((r) => Boolean(r.isDemo)).delete(),
        db.subjects.filter((r) => Boolean(r.isDemo)).delete(),
        db.learningNodes.filter((r) => Boolean(r.isDemo)).delete(),
        db.studySessions.filter((r) => Boolean(r.isDemo)).delete(),
        db.codingItems.filter((r) => Boolean(r.isDemo)).delete(),
        db.projects.filter((r) => Boolean(r.isDemo)).delete(),
        db.habits.filter((r) => Boolean(r.isDemo)).delete(),
        db.habitLogs.filter((r) => Boolean(r.isDemo)).delete(),
        db.goals.filter((r) => Boolean(r.isDemo)).delete(),
        db.journalEntries.filter((r) => Boolean(r.isDemo)).delete(),
        db.tasks.filter((r) => Boolean(r.isDemo)).delete(),
      ]);

      await db.preferences.update('default', {
        demoModeActive: false,
        updatedAt: new Date().toISOString(),
      });
    },
  );
}

export async function seedDemoData(timeZone = 'Asia/Kolkata'): Promise<void> {
  await clearDemoData();

  const now = new Date().toISOString();
  const today = todayIso(timeZone);
  const month = currentMonthIso(timeZone);
  const prevMonth = addMonthsIso(month, -1);

  const accMainId = generateId();
  const accCashId = generateId();
  const accSavingsId = generateId();

  const accounts: FinancialAccount[] = [
    {
      id: accMainId,
      name: 'HDFC Primary Checking',
      type: 'bank',
      institution: 'HDFC Bank',
      openingBalanceMinor: 4250000, // ₹42,500
      color: '#6366F1',
      isArchived: false,
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: accCashId,
      name: 'Cash Wallet',
      type: 'cash',
      openingBalanceMinor: 350000, // ₹3,500
      color: '#10B981',
      isArchived: false,
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: accSavingsId,
      name: 'Emergency Reserve Vault',
      type: 'savings',
      institution: 'SBI Savings',
      openingBalanceMinor: 12000000, // ₹1,20,000
      color: '#06B6D4',
      isArchived: false,
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
  ];

  const tx = (
    partial: Omit<Transaction, 'id' | 'occurredAt' | 'createdAt' | 'updatedAt' | 'isDemo'>,
  ): Transaction => ({
    ...partial,
    id: generateId(),
    occurredAt: `${partial.date}T10:30:00.000Z`,
    isDemo: true,
    createdAt: now,
    updatedAt: now,
  });

  const transactions: Transaction[] = [
    // Previous month
    tx({
      type: 'income',
      amountMinor: 7500000,
      accountId: accMainId,
      category: 'Salary',
      incomeSource: 'salary',
      incomeStatus: 'received',
      date: `${prevMonth}-01`,
      description: 'Monthly Tech Salary',
      isRecurring: true,
      recurrenceRule: 'monthly',
    }),
    tx({
      type: 'expense',
      amountMinor: 1650000,
      accountId: accMainId,
      category: 'Housing & Rent',
      essentiality: 'essential',
      date: `${prevMonth}-03`,
      description: 'Apartment Rent',
      isRecurring: true,
      recurrenceRule: 'monthly',
    }),
    tx({
      type: 'expense',
      amountMinor: 640000,
      accountId: accMainId,
      category: 'Groceries',
      essentiality: 'essential',
      date: `${prevMonth}-11`,
      description: 'Monthly Groceries & Fresh Produce',
      isRecurring: false,
      recurrenceRule: 'none',
    }),
    tx({
      type: 'expense',
      amountMinor: 320000,
      accountId: accMainId,
      category: 'Dining & Coffee',
      essentiality: 'discretionary',
      date: `${prevMonth}-19`,
      description: 'Weekend Dinner & Cafe Study',
      isRecurring: false,
      recurrenceRule: 'none',
    }),
    // Current month
    tx({
      type: 'income',
      amountMinor: 7500000,
      accountId: accMainId,
      category: 'Salary',
      incomeSource: 'salary',
      incomeStatus: 'received',
      expectedAmountMinor: 7500000,
      date: `${month}-01`,
      description: 'Monthly Tech Salary',
      isRecurring: true,
      recurrenceRule: 'monthly',
    }),
    tx({
      type: 'income',
      amountMinor: 1800000,
      accountId: accMainId,
      category: 'Freelance',
      incomeSource: 'freelance',
      incomeStatus: 'received',
      date: `${month}-05`,
      description: 'Embedded Firmware Consulting',
      isRecurring: false,
      recurrenceRule: 'none',
    }),
    tx({
      type: 'income',
      amountMinor: 1200000,
      accountId: accMainId,
      category: 'Side Business',
      incomeSource: 'side_business',
      incomeStatus: 'expected',
      expectedAmountMinor: 1200000,
      date: `${month}-25`,
      description: 'Expected UI Kit Royalty Payout',
      isRecurring: false,
      recurrenceRule: 'none',
    }),
    tx({
      type: 'expense',
      amountMinor: 1650000,
      accountId: accMainId,
      category: 'Housing & Rent',
      essentiality: 'essential',
      date: `${month}-02`,
      description: 'Apartment Rent',
      isRecurring: true,
      recurrenceRule: 'monthly',
    }),
    tx({
      type: 'expense',
      amountMinor: 149900,
      accountId: accMainId,
      category: 'Utilities & Internet',
      essentiality: 'essential',
      date: `${month}-04`,
      description: 'Fiber Broadband & Electricity',
      isRecurring: true,
      recurrenceRule: 'monthly',
    }),
    tx({
      type: 'expense',
      amountMinor: 520000,
      accountId: accMainId,
      category: 'Groceries',
      essentiality: 'essential',
      date: `${month}-06`,
      description: 'Supermarket & Pantry Restock',
      isRecurring: false,
      recurrenceRule: 'none',
    }),
    tx({
      type: 'expense',
      amountMinor: 245000,
      accountId: accMainId,
      category: 'Education & Books',
      essentiality: 'essential',
      date: `${month}-07`,
      description: 'Semiconductor Physics Textbooks',
      isRecurring: false,
      recurrenceRule: 'none',
    }),
    tx({
      type: 'expense',
      amountMinor: 85000,
      accountId: accCashId,
      category: 'Transport',
      essentiality: 'essential',
      date: addDaysIso(today, -2),
      description: 'Metro & Local Commute',
      isRecurring: false,
      recurrenceRule: 'none',
    }),
    tx({
      type: 'expense',
      amountMinor: 195000,
      accountId: accMainId,
      category: 'Dining & Coffee',
      essentiality: 'discretionary',
      date: addDaysIso(today, -1),
      description: 'Coffee & Team Lunch',
      isRecurring: false,
      recurrenceRule: 'none',
    }),
    tx({
      type: 'transfer',
      amountMinor: 1500000,
      accountId: accMainId,
      toAccountId: accSavingsId,
      category: 'Internal Transfer',
      date: `${month}-05`,
      description: 'Monthly Emergency Fund Allocation',
      isRecurring: true,
      recurrenceRule: 'monthly',
    }),
  ];

  const budgets: Budget[] = [
    {
      id: generateId(),
      month,
      category: '__TOTAL__',
      limitMinor: 4200000, // ₹42,000
      notes: 'Overall monthly spending cap excluding transfers',
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: generateId(),
      month,
      category: 'Groceries',
      limitMinor: 750000,
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: generateId(),
      month,
      category: 'Dining & Coffee',
      limitMinor: 350000,
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: generateId(),
      month,
      category: 'Education & Books',
      limitMinor: 400000,
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
  ];

  const loan1Id = generateId();
  const loan2Id = generateId();
  const loans: Loan[] = [
    {
      id: loan1Id,
      name: 'Education & Workstation Loan',
      lender: 'Axis Bank',
      principalMinor: 32000000, // ₹3,20,000
      annualInterestRate: 9.25,
      emiMinor: 1020000, // ₹10,200
      totalInstallments: 36,
      paidInstallments: 14,
      startDate: addMonthsIso(month, -14) + '-05',
      paymentDay: 10,
      linkedAccountId: accMainId,
      notes: 'Full amortization parameters available.',
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: loan2Id,
      name: 'Zero-Cost Laptop EMI',
      lender: 'HDFC Card EMI',
      emiMinor: 450000, // ₹4,500
      totalInstallments: 12,
      paidInstallments: 5,
      startDate: addMonthsIso(month, -5) + '-15',
      paymentDay: 15,
      notes: 'Interest rate & principal omitted intentionally to demonstrate honest partial handling.',
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
  ];

  const loanPayments: LoanPayment[] = [
    {
      id: generateId(),
      loanId: loan1Id,
      amountMinor: 1020000,
      paymentDate: `${prevMonth}-10`,
      notes: 'Installment #14',
      isDemo: true,
      createdAt: now,
    },
  ];

  const goal1Id = generateId();
  const goal2Id = generateId();
  const savingsGoals: SavingsGoal[] = [
    {
      id: goal1Id,
      name: '6-Month Emergency Fund',
      category: 'Emergency Fund',
      targetAmountMinor: 25000000, // ₹2,50,000
      currentSavedMinor: 13500000, // ₹1,35,000
      monthlyTargetMinor: 1500000, // ₹15,000
      targetDate: addMonthsIso(month, 8) + '-01',
      linkedAccountId: accSavingsId,
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: goal2Id,
      name: 'FPGA & Lab Equipment Fund',
      category: 'Education & Gear',
      targetAmountMinor: 6000000, // ₹60,000
      currentSavedMinor: 2200000, // ₹22,000
      monthlyTargetMinor: 600000, // ₹6,000
      targetDate: addMonthsIso(month, 6) + '-01',
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
  ];

  const savingsContributions: SavingsContribution[] = [
    {
      id: generateId(),
      goalId: goal1Id,
      amountMinor: 1500000,
      date: `${month}-05`,
      notes: 'Automated monthly transfer',
      isDemo: true,
      createdAt: now,
    },
  ];

  // Subjects & Learning Nodes
  const subMathId = generateId();
  const subWebId = generateId();
  const subSemiId = generateId();

  const subjects: Subject[] = [
    {
      id: subMathId,
      name: 'Mathematics',
      color: '#6366F1',
      targetHoursPerWeek: 6,
      description: 'Linear Algebra, Probability, and Differential Equations',
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: subWebId,
      name: 'Web Development',
      color: '#10B981',
      targetHoursPerWeek: 8,
      description: 'TypeScript, React architecture, performance & local-first apps',
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: subSemiId,
      name: 'Semiconductor Engineering',
      color: '#F59E0B',
      targetHoursPerWeek: 5,
      description: 'MOSFET physics, CMOS fabrication & timing analysis',
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
  ];

  const chMath1 = generateId();
  const chWeb1 = generateId();
  const chSemi1 = generateId();

  const learningNodes: LearningNode[] = [
    {
      id: chMath1,
      subjectId: subMathId,
      level: 'chapter',
      title: 'Eigenvalues & Spectral Decomposition',
      difficulty: 'intermediate',
      status: 'in_progress',
      understanding: 4,
      studyMinutesLogged: 195,
      resources: [{ label: '3Blue1Brown Essence of Linear Algebra' }],
      order: 0,
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: generateId(),
      subjectId: subMathId,
      parentId: chMath1,
      level: 'topic',
      title: 'Characteristic Polynomials & Diagonalization',
      difficulty: 'intermediate',
      status: 'completed',
      understanding: 5,
      nextRevisionDate: addDaysIso(today, 5),
      studyMinutesLogged: 110,
      resources: [],
      notes: 'Practice symmetric matrix orthogonal diagonalization proofs.',
      order: 1,
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: chWeb1,
      subjectId: subWebId,
      level: 'chapter',
      title: 'IndexedDB & Local-First Sync Patterns',
      difficulty: 'advanced',
      status: 'completed',
      understanding: 5,
      studyMinutesLogged: 240,
      resources: [{ label: 'Dexie.js Documentation', url: 'https://dexie.org' }],
      milestoneLabel: 'Production Storage Layer',
      order: 0,
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: chSemi1,
      subjectId: subSemiId,
      level: 'chapter',
      title: 'Carrier Transport & PN Junctions',
      difficulty: 'advanced',
      status: 'review_needed',
      understanding: 3,
      nextRevisionDate: addDaysIso(today, 1),
      studyMinutesLogged: 145,
      resources: [{ label: 'Neaman Semiconductor Physics Ch. 5' }],
      order: 0,
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
  ];

  const studySessions: StudySession[] = [6, 5, 4, 3, 2, 1, 0].map((daysAgo, idx) => {
    const d = addDaysIso(today, -daysAgo);
    const subj = [subMathId, subWebId, subSemiId][idx % 3]!;
    const mins = [65, 90, 50, 110, 75, 80, 45][idx]!;
    return {
      id: generateId(),
      subjectId: subj,
      mode: idx % 2 === 0 ? 'pomodoro' : 'stopwatch',
      startedAt: `${d}T18:00:00.000Z`,
      endedAt: `${d}T19:15:00.000Z`,
      durationMinutes: mins,
      notes: 'Focused deep-work study block',
      isDemo: true,
      createdAt: now,
    };
  });

  const codingItems: CodingItem[] = [
    {
      id: generateId(),
      kind: 'language',
      title: 'TypeScript Strict Patterns',
      language: 'TypeScript',
      progressPercent: 82,
      exercisesCompleted: 41,
      targetExercises: 50,
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: generateId(),
      kind: 'language',
      title: 'Modern C++20 & Memory Models',
      language: 'C++',
      progressPercent: 58,
      exercisesCompleted: 29,
      targetExercises: 50,
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: generateId(),
      kind: 'course',
      title: 'MIT 6.004 Computation Structures',
      language: 'Verilog / C',
      progressPercent: 45,
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
  ];

  const projects: ProjectItem[] = [
    {
      id: generateId(),
      title: 'RISC-V Single-Cycle Core Simulator',
      stage: 'in_progress',
      githubUrl: 'https://github.com/example/riscv-sim',
      deadline: addDaysIso(today, 14),
      techStack: ['C++', 'CMake', 'Catch2'],
      milestones: [
        { id: generateId(), title: 'Instruction decoder & ALU', done: true },
        { id: generateId(), title: 'Branch predictor unit', done: false },
      ],
      notes: 'Implementing RV32I base integer instruction set.',
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: generateId(),
      title: 'Local-First Personal Finance CLI',
      stage: 'completed',
      techStack: ['TypeScript', 'SQLite', 'Zod'],
      milestones: [{ id: generateId(), title: 'Double-entry ledger tests', done: true }],
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: generateId(),
      title: 'SPICE Netlist Visualizer',
      stage: 'planning',
      deadline: addDaysIso(today, 30),
      techStack: ['React', 'SVG', 'WebWorkers'],
      milestones: [{ id: generateId(), title: 'Define netlist AST schema', done: false }],
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
  ];

  const habit1 = generateId();
  const habit2 = generateId();
  const habit3 = generateId();
  const habit4 = generateId();
  const habits: Habit[] = [
    {
      id: habit1,
      name: 'Mathematics Practice',
      category: 'Learning',
      frequency: 'daily',
      targetDaysPerWeek: 7,
      reminderTime: '08:00',
      archived: false,
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: habit2,
      name: 'Coding Practice (45m)',
      category: 'Engineering',
      frequency: 'daily',
      targetDaysPerWeek: 6,
      archived: false,
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: habit3,
      name: 'Strength & Mobility Exercise',
      category: 'Health',
      frequency: 'weekly',
      targetDaysPerWeek: 5,
      archived: false,
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: habit4,
      name: 'Evening Finance & Journal Review',
      category: 'Mindfulness',
      frequency: 'daily',
      targetDaysPerWeek: 7,
      reminderTime: '21:30',
      archived: false,
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
  ];

  const habitLogs: HabitLog[] = [];
  for (let i = 1; i <= 14; i++) {
    const d = addDaysIso(today, -i);
    habitLogs.push({
      id: generateId(),
      habitId: habit1,
      date: d,
      status: i === 4 ? 'skipped' : 'completed',
      isDemo: true,
      createdAt: now,
    });
    if (i % 3 !== 0) {
      habitLogs.push({
        id: generateId(),
        habitId: habit2,
        date: d,
        status: 'completed',
        isDemo: true,
        createdAt: now,
      });
    }
    if (i % 2 === 1) {
      habitLogs.push({
        id: generateId(),
        habitId: habit3,
        date: d,
        status: 'completed',
        isDemo: true,
        createdAt: now,
      });
    }
  }

  const goals: LifeGoal[] = [
    {
      id: generateId(),
      title: 'Build 6-Month Emergency Runway',
      horizon: 'yearly',
      category: 'Finance',
      priority: 'high',
      targetDate: addMonthsIso(month, 8) + '-01',
      status: 'active',
      progressPercent: 54,
      linkedSavingsGoalId: goal1Id,
      milestones: [
        { id: generateId(), title: 'Reach ₹1,00,000 milestone', done: true },
        { id: generateId(), title: 'Reach ₹2,50,000 target', done: false },
      ],
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: generateId(),
      title: 'Complete Semiconductor Physics & VLSI Track',
      horizon: 'quarterly',
      category: 'Education',
      priority: 'high',
      targetDate: addDaysIso(today, 60),
      status: 'active',
      progressPercent: 40,
      linkedSubjectId: subSemiId,
      milestones: [
        { id: generateId(), title: 'Finish Carrier Transport chapter', done: true },
        { id: generateId(), title: 'Simulate CMOS inverter characteristics', done: false },
      ],
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: generateId(),
      title: 'Achieve Financial Independence Foundation',
      horizon: 'long_term',
      category: 'Career & Wealth',
      priority: 'high',
      status: 'active',
      progressPercent: 28,
      milestones: [
        { id: generateId(), title: 'Zero high-interest consumer debt', done: true },
        { id: generateId(), title: 'Maintain 30%+ monthly savings rate', done: false },
      ],
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
  ];

  const journalEntries: JournalEntry[] = [
    {
      id: generateId(),
      date: today,
      title: 'Steady Momentum & Deep Focus',
      content:
        'Cleared morning mathematics drills before checking messages. Noticed how blocking two uninterrupted hours drastically lowers mental friction.',
      mood: 'focused',
      gratitude: ['Supportive mentors', 'Quiet morning study hours'],
      achievements: ['Completed Linear Algebra problem set', 'Logged monthly budget check-in'],
      challenges: 'Afternoon energy dipped slightly after lunch.',
      prompts: {
        learnedToday: 'Orthogonal diagonalization simplifies quadratic forms cleanly.',
        wentWell: 'Kept discretionary spending minimal this week.',
        couldImprove: 'Start evening wind-down 30 minutes earlier.',
        focusTomorrow: 'Finish RISC-V decoder tests and review PN junction notes.',
      },
      tags: ['focus', 'math', 'routine'],
      reflectionType: 'daily',
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: generateId(),
      date: addDaysIso(today, -3),
      title: 'Weekly Synthesis',
      content:
        'Good balance between technical study and financial discipline. Need to guard sleep consistency during late project pushes.',
      mood: 'calm',
      gratitude: ['Steady health', 'Progress on side projects'],
      achievements: ['5/7 days habit consistency'],
      prompts: {
        learnedToday: 'Rest days prevent burnout without losing long-term cadence.',
      },
      tags: ['weekly-review'],
      reflectionType: 'weekly',
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
  ];

  const tasks: PlannerTask[] = [
    {
      id: generateId(),
      title: 'Morning Linear Algebra Drills',
      category: 'Study',
      priority: 'high',
      status: 'done',
      date: today,
      startTime: '08:00',
      endTime: '09:30',
      blockType: 'study',
      recurrence: 'daily',
      order: 0,
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: generateId(),
      title: 'RISC-V Decoder Implementation',
      category: 'Deep Work',
      priority: 'high',
      status: 'in_progress',
      date: today,
      dueDate: addDaysIso(today, 3),
      startTime: '19:00',
      endTime: '21:00',
      blockType: 'task',
      recurrence: 'none',
      order: 1,
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: generateId(),
      title: 'Overnight Monitoring / Night Study Shift',
      category: 'Work Shift',
      priority: 'medium',
      status: 'todo',
      date: today,
      startTime: '22:30',
      endTime: '06:00',
      crossesMidnight: true,
      blockType: 'work_shift',
      recurrence: 'none',
      notes: 'Demonstrates overnight time-block spanning midnight cleanly.',
      order: 2,
      isDemo: true,
      createdAt: now,
      updatedAt: now,
    },
  ];

  await db.transaction(
    'rw',
    [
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
      db.preferences,
    ],
    async () => {
      await db.accounts.bulkPut(accounts);
      await db.transactions.bulkPut(transactions);
      await db.budgets.bulkPut(budgets);
      await db.loans.bulkPut(loans);
      await db.loanPayments.bulkPut(loanPayments);
      await db.savingsGoals.bulkPut(savingsGoals);
      await db.savingsContributions.bulkPut(savingsContributions);
      await db.subjects.bulkPut(subjects);
      await db.learningNodes.bulkPut(learningNodes);
      await db.studySessions.bulkPut(studySessions);
      await db.codingItems.bulkPut(codingItems);
      await db.projects.bulkPut(projects);
      await db.habits.bulkPut(habits);
      await db.habitLogs.bulkPut(habitLogs);
      await db.goals.bulkPut(goals);
      await db.journalEntries.bulkPut(journalEntries);
      await db.tasks.bulkPut(tasks);
      await db.preferences.update('default', {
        demoModeActive: true,
        updatedAt: now,
      });
    },
  );
}
