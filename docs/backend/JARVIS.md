# JARVIS on the V2 preview

The assistant opens in Device mode. Expense, task and timer commands stay local. A signed-in owner can choose **Open Cloud chat** to send a message to Groq. Chat cannot read Life OS records or execute actions.

## Deployment

1. Use the V2 Supabase project with the existing owner and session policies. Apply `0012_jarvis_free_trial.sql` after the V2 foundation migrations. Only the service role can reserve usage and settle replies.
2. Set `GROQ_API_KEY` under Edge Function secrets. Keep it out of Vite, the APK and Git. Use a free Groq project. App limits cannot guarantee the price of a paid provider plan.
3. Deploy `supabase/functions/jarvis/index.ts` with JWT verification enabled. The function also validates the session and the registered owner. Leave `GROQ_FREE_SEARCH_CONFIRMED` unset. Browser Search requires separate confirmation of cost and a test with the provider.
4. In the signed-in preview, open Cloud chat, send a short non-sensitive prompt, resume it in Saved chats, verify the request in AI usage and delete the test chat. Test each model separately. A configured secret only indicates presence. A successful chat verifies provider access.

## Data and limits

- Ordinary messages include up to four recent exchanges from the same chat. Completed pairs and citation metadata are stored in the owner's Supabase account. History shows the latest 100 chats and up to 50 exchanges per chat. Deleting a chat removes its messages. The usage ledger remains for quota accounting.
- Wiki is opt-in for a single public topic. The topic goes to English Wikipedia and Groq, with no chat history. The assistant uses a page summary and provides the link and retrieval time. Check time-sensitive claims against an official source.
- Each model has a rolling limit of 80 attempts and 160,000 tokens per 24 hours, with 8 attempts and 7,200 tokens per minute. Reservations can temporarily reduce availability. The provider's organization limits can take effect earlier. There is no paid fallback.
- Set the owner's existing `ai_budget_config.emergency_disable` flag to pause new cloud messages. Device commands continue to work.

## Local checks

Run `npm test`, `npm run build` and `deno test --allow-env supabase/functions/jarvis/groq_test.ts`. The server tests mock provider and database requests and require no credentials.
