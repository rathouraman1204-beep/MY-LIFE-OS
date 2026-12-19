# JARVIS on the V2 preview

Open JARVIS from the header or swipe left. The same composer handles Life OS requests and general questions. Check the label before sending. GPT-OSS 120B on Groq is the default in V2.2 Preview 2. Select 20B under Chat tools. Sending a general question starts chat immediately. The globe selects Web for this question.

- Ask “How much did I spend yesterday?”, then “And last month?”. Date filters use the profile time zone. This week starts on Monday. Comparisons use the current month so far and the full previous month.
- Try “What tasks are pending?”, “How much leave is left?”, “How productive was I this week?” or “My salary”. Pay is estimated from recorded shifts. Savings show recorded income minus spending, excluding transfers and expected income.
- Try “Add 150 for petrol”, “Task revise maths”, “Create project Portfolio” or “Start a 45-minute coding session”. Explicit food and fuel commands can save immediately with Undo. Other actions show a review. Saved records follow normal Life OS sync rules.

Supported personal requests use local data, which may be incomplete before sync. Local answers are session-only. The cloud model has no direct database access and cannot initiate an action. Unrecognized questions can go to Groq. Avoid typing credentials or private information in general questions. Dictation may use the browser’s speech service.

## Deployment

1. Use the V2 Supabase project with the existing owner and session policies. Apply `0012_jarvis_free_trial.sql` after the V2 foundation migrations. Only the service role can reserve usage and settle replies.
2. Set `GROQ_API_KEY` under Edge Function secrets. The original V2 secret name `Groq_api_key` is also accepted. Keep it out of Vite, the APK and Git. Use a free Groq project. App limits cannot guarantee the price of a paid provider plan.
3. Deploy `supabase/functions/jarvis/index.ts` with JWT verification enabled. The function also validates the session and the registered owner. The V2.2 Preview 2 Web option uses Groq Browser Search. Set `GROQ_FREE_SEARCH_CONFIRMED=false` to disable the browser tool. Check Groq plan availability and pricing before use on a billed project.
4. In the signed-in preview, open JARVIS, send a short non-sensitive prompt, resume it in Saved chats, verify the request in AI usage and delete the test chat. Test each model separately. A configured secret only indicates presence. A successful chat verifies provider access.

## Data and limits

- Ordinary messages include up to four recent exchanges from the same chat. Completed pairs and citation metadata are stored in the owner's Supabase account. History shows the latest 100 chats and up to 50 exchanges per chat. Deleting a chat removes its messages. The usage ledger remains for quota accounting.
- Web uses Groq Browser Search. JARVIS automatically searches for current information, including news, people and prices. A lookup does not send chat history. Wiki uses an encyclopedia summary. Current US and Indian leadership questions use dedicated incumbent checks in either mode. A short clarification may repeat a fixed public source check from the previous question.
- The US lookup checks USA.gov, the White House and the Wikipedia incumbent field. India uses the Wikipedia incumbent field. Conflicting names stop the answer. An unavailable source is omitted. JARVIS shows links and the retrieval time. Current weather uses a named city via Open-Meteo. Currency conversions use the dated Frankfurter reference rate. BBC and Google News RSS offer recent headlines. Headlines cannot verify tick-by-tick prices or sports scores.
- Web queries may send the public topic to Wikipedia and Google News, a city to Open-Meteo or a currency pair to Frankfurter. Groq can summarize fetched text. Direct name and currency answers skip model inference and count toward the app request limit with zero model tokens. The dedicated feeds and Wiki do not use the Groq browser tool.
- Each model has a rolling limit of 80 attempts and 160,000 tokens per 24 hours, with 8 attempts and 7,200 tokens per minute. Reservations can temporarily reduce availability. The provider's organization limits can take effect earlier. There is no paid fallback.
- Set the owner's existing `ai_budget_config.emergency_disable` flag to pause new cloud messages. Device commands continue to work.

## Local checks

Run `npm test`, `npm run build` and `deno test --allow-env supabase/functions/jarvis/groq_test.ts`. The server tests mock provider and database requests and require no credentials.

### How JARVIS selects search results

Web requires the Groq browser_search tool and reads browser_results from executed_tools alongside search_results and annotations. Only HTTPS source metadata is used for links. Neither hidden reasoning nor raw tool logs are returned. An answer without usable sources cannot be shown as verified. If browsing is unavailable, a direct public result may appear as limited coverage. Otherwise the user can open an external browser search. This link only sends the topic to Google when tapped.

Try “Search the web for Jensen Huang”, then “What did I spend on petrol today?” and “Petrol price in Delhi today”. The middle question must stay local. Browser search is for public information and cannot read the phone screen, signed-in sessions or private content. The separate jarvis-openai deployment is retained for switching later. This APK never falls back to it.
