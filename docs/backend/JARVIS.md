# JARVIS on the V2 preview

Open JARVIS from the header or swipe left. The same composer handles Life OS requests and general questions. Check the label before sending. JARVIS asks before enabling Groq for this session. Closing the assistant or starting a new chat resets that permission.

- Ask “How much did I spend yesterday?”, then “And last month?”. Date filters use the profile time zone. This week starts on Monday. Comparisons use the current month so far and the full previous month.
- Try “What tasks are pending?”, “How much leave is left?”, “How productive was I this week?” or “My salary”. Pay is estimated from recorded shifts. Savings show recorded income minus spending, excluding transfers and expected income.
- Try “Add 150 for petrol”, “Task revise maths”, “Create project Portfolio” or “Start a 45-minute coding session”. Review the proposed change before saving. Saved records follow normal Life OS sync rules.

Supported personal requests use local data, which may be incomplete before sync. Local answers are session-only. The cloud model has no direct database access and cannot initiate an action. Unrecognized questions can go to Groq after consent. Avoid typing credentials or private information in general questions. Dictation may use the browser’s speech service.

## Deployment

1. Use the V2 Supabase project with the existing owner and session policies. Apply `0012_jarvis_free_trial.sql` after the V2 foundation migrations. Only the service role can reserve usage and settle replies.
2. Set `GROQ_API_KEY` under Edge Function secrets. The original V2 secret name `Groq_api_key` is also accepted. Keep it out of Vite, the APK and Git. Use a free Groq project. App limits cannot guarantee the price of a paid provider plan.
3. Deploy `supabase/functions/jarvis/index.ts` with JWT verification enabled. The function also validates the session and the registered owner. Leave `GROQ_FREE_SEARCH_CONFIRMED` unset. Browser Search requires separate confirmation of cost and a test with the provider.
4. In the signed-in preview, open JARVIS, send a short non-sensitive prompt, resume it in Saved chats, verify the request in AI usage and delete the test chat. Test each model separately. A configured secret only indicates presence. A successful chat verifies provider access.

## Data and limits

- Ordinary messages include up to four recent exchanges from the same chat. Completed pairs and citation metadata are stored in the owner's Supabase account. History shows the latest 100 chats and up to 50 exchanges per chat. Deleting a chat removes its messages. The usage ledger remains for quota accounting.
- Web uses selected public sources. For time-sensitive questions JARVIS suggests a search automatically. The owner confirms each public topic. A lookup does not send chat history. Wiki uses an encyclopedia summary. Current US and Indian leadership questions use dedicated incumbent checks in either mode. A short clarification may repeat a fixed public source check from the previous question.
- The US lookup checks USA.gov, the White House and the Wikipedia incumbent field. India uses the Wikipedia incumbent field. Conflicting names stop the answer. An unavailable source is omitted. JARVIS shows links and the retrieval time. Current weather uses a named city via Open-Meteo. Currency conversions use the dated Frankfurter reference rate. BBC and Google News RSS offer recent headlines. Headlines cannot verify tick-by-tick prices or sports scores.
- Web queries may send the public topic to Wikipedia and Google News, a city to Open-Meteo or a currency pair to Frankfurter. Groq can summarize fetched text. Direct name and currency answers skip model inference and count toward the app request limit with zero model tokens. These lookups do not use the separately priced Groq browser tool.
- Each model has a rolling limit of 80 attempts and 160,000 tokens per 24 hours, with 8 attempts and 7,200 tokens per minute. Reservations can temporarily reduce availability. The provider's organization limits can take effect earlier. There is no paid fallback.
- Set the owner's existing `ai_budget_config.emergency_disable` flag to pause new cloud messages. Device commands continue to work.

## Local checks

Run `npm test`, `npm run build` and `deno test --allow-env supabase/functions/jarvis/groq_test.ts`. The server tests mock provider and database requests and require no credentials.

### How JARVIS selects search results

The confirmation shows the public topic extracted from the current question. For example, “can you do a web search on Jensen Huang” looks up “Jensen Huang”. The server checks the original message for private information before extracting the topic. A lookup never resolves “him” or “it” by appending previous messages.

Web tries a matching Wikipedia introduction for general topics. Exact English titles can return a short attributed extract. Explicit news requests skip biographies. News search matches the topic in the headline before ranking and limiting results. It uses seven days by default, or the named publication month or range at the end of the question, e.g. “Jensen Huang news in October–November 2026”. A missing year defaults to the most recent start month. Dates refer to publication in UTC. JARVIS can show headlines directly or summarize them with numbered links. When no results match, use a shorter topic or check the spelling. These providers cover selected public sources, not arbitrary pages.
