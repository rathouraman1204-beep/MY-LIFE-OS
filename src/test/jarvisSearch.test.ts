import { expect, it } from 'vitest';
import { publicSearchMode, searchTopic } from '../../supabase/functions/_shared/publicQuestions';
import { routeQuestion } from '@/features/assistant/intents';

it.each([
  'What deal happened between India and USA at the G20 in Florida this week?',
  'Search the web for Jensen Huang', 'Who is Jensen Huang?', 'Latest AI news',
  'Petrol price in Delhi today', 'Nvidia ka CEO kaun hai?', 'Search for photosynthesis',
])('uses Groq Browser Search for %s', q=>{
  expect(routeQuestion(q,'INR')).toBeNull();
  expect(publicSearchMode(q)).toBe('web');
  expect(searchTopic(q)).toBeTruthy();
});

it('keeps private records and general explanations out of automatic web searches',()=>{
  for (const q of ['What did I spend on petrol today?','Search for my salary','Explain binary search',
    'Search the web for gsk_xxxxxx','Look up sk-proj-sampleIdentifier','मेरे खर्च आज']) {
    expect(publicSearchMode(q)).toBe('');
  }
  expect(routeQuestion('My petrol costs today','INR')).toMatchObject({topic:'spend'});
  expect(publicSearchMode('Weather in Chennai')).toBe('live');
  expect(publicSearchMode('Who is the president of the USA?')).toBe('live');
});
