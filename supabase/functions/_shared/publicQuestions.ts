// Shared, side-effect-free routing. Personal tools run before public searches.
export type Office = 'usPresident' | 'indiaPresident' | 'indiaPM';

export function officeFor(question: string): Office | undefined {
  const q = question.toLowerCase().replace(/\bu\.s(?:\.a)?\.?\b/g, 'usa').trim();
  // Don't answer historical, biographical or electoral questions with the incumbent.
  if (/\b(was|were|former|first|next|previous|vice|election|history|before|after|will|would|term|salary|age|powers|when|why|where|how|elected|candidate|second|last|birth|wife|family|running|vice-president|of [a-z]+ company)\b|\b\d{4}\b|पहले|पूर्व/.test(q)) return;
  if (!/\b(who|kaun|kon|name|incumbent|current|present)\b|कौन|नाम/.test(q)
    && !/^(?:the )?(?:usa?|american|indian|india|president|prime minister|potus)[\s\w'.?]{0,35}$/i.test(q)) return;
  const usa = /\b(usa?|united states|america|american|potus)\b|अमेरिका/.test(q);
  const india = /\b(india|bharat|indian)\b|भारत/.test(q);
  if (usa === india || /\b(tell me about|news|actions|details|visit|speech|about|meet|meeting|role|duties)\b/.test(q)) return;
  const president = /\b(president|rashtrapati|rastrapati|potus)\b|राष्ट्रपति/.test(q);
  const pm = /\b(pm|prime minister|pradhan mantri)\b|प्रधानमंत्री/.test(q);
  if (pm && !president && india) return 'indiaPM';
  if (president && !pm) return usa ? 'usPresident' : 'indiaPresident';
}

export function language(q: string) {
  if (/\b(?:in english|english (?:please|mein|me))\b/i.test(q)) return 'English';
  if (/[\u0900-\u097f]|\bin hindi\b/i.test(q)) return 'Hindi';
  if (/\b(hinglish|kon|kaun|kya|abhi|aaj|batao|btao|kitna|kaisa|hai|samjhao|mein)\b/i.test(q)) return 'Hinglish';
  return 'English';
}

export function privateText(q: string) {
  return /\b(my|mine|mera|meri|mere|password|passcode|bank account|otp|upi|expense[s]?|salary|spent|spending|transactions?|api key)\b|@|https?:|(?:gsk_|sb_secret_)|\d{8,}|मेरा|मेरी/i.test(q);
}

export function needsLive(q: string) {
  if (officeFor(q)) return true;
  if (/\b(was|were|former|history|historical|previous|first|in \d{4})\b/i.test(q)) return false;
  return /\b(latest|currently|breaking news|headlines?|live|weather|temperature|forecast|president|prime minister|exchange rate|stock price|sports? scores?|today.s news|news today|current|right now|aaj|abhi|mausam)\b|मौसम|ताज़ा|आज/i.test(q)
    || /\b(?:usd|inr|gbp|eur|jpy|aud|cad)\s+(?:in|to)\s+[a-z]{3}\b/i.test(q)
    || /\b(news|price|score|stock|rate|version|ceo)\b/i.test(q) && /\b(today|now|who is|recent)\b/i.test(q);
}
