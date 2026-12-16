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

// Drop conversational lead-ins, including misspellings before "web search".
// Only use the current question. Never expand a pronoun from private chat history.
const searchRequest = /\b(?:web search|internet search|search (?:the )?(?:web|internet|net|online)|browse (?:the )?(?:web|internet)|look up|search (?:for|about|on)|google for|search kar(?:o)?)\b|^(?:please )?search\b/i;

export function searchTopic(question: string) {
  const q = question.trim().replace(/\s+/g, ' ').replace(/[?!.।]+$/, '').trim();
  const request = searchRequest.exec(q);
  const subject = request
    ? q.slice(request.index + request[0].length).replace(/^[\s,:-]*(?:(?:on|for|about|of|regarding)\s+)?/i, '')
    : q;
  const target = request && !subject.trim() ? q.slice(0, request.index).replace(/[?.,!\s]+$/, '') : subject;
  if (request && !subject.trim() && !/^(?:who is|what is|what happened|tell me about)\b/i.test(target)) return '';
  const topic = target.replace(/^(?:please |so )?(?:(?:can|could|would) you )?(?:tell me (?:more )?about|give me information (?:on|about)|who (?:is|are)|what (?:is|are))\s+(?:the )?/i, '')
    .replace(/\s+(?:please|on the web|in english|in hindi|in hinglish|kaun hai|kon hai)$/i, '').trim();
  return /^(?:it|that|him|her|them|this|this topic|about him|about her)$/i.test(topic) ? '' : topic;
}

export function needsLive(q: string) {
  if (officeFor(q) || searchRequest.test(q.trim()) ||
    /^(?:(?:please|so) )?(?:who is|what happened (?:to|with))\s+\S/i.test(q.trim())) return true;
  if (/\b(was|were|former|history|historical|previous|first|in \d{4})\b/i.test(q)) return false;
  return /\b(latest|currently|news|headlines?|live|weather|temperature|forecast|president|prime minister|exchange rate|stock price|sports? scores?|today.s news|news today|current|right now|aaj|abhi|mausam)\b|मौसम|ताज़ा|आज/i.test(q)
    || /\b(?:usd|inr|gbp|eur|jpy|aud|cad)\s+(?:in|to)\s+[a-z]{3}\b/i.test(q)
    || /\b(news|price|score|stock|rate|version|ceo)\b/i.test(q) && /\b(today|now|who is|recent)\b/i.test(q);
}
