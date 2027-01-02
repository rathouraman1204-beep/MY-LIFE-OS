# JARVIS assistant and AI plan

## Presentation

Android 16 does not give a third-party app a public overlay that can float above every other app. `SYSTEM_ALERT_WINDOW` is not used. The supported path is the existing assistant role: `VoiceInteractionSession` invokes AMAX, and `AssistActivity` uses the same translucent bottom-panel window as LIFE OS V2. The previous app stays visible behind a dimmed transparent window where Android allows it.

## Local actions

Expense, income, and transfer phrases are parsed on the phone. A clear draft is shown for confirmation. Ambiguous amounts or intent are not saved. Confirmed rows use the existing Room transaction path and outbox.

## AI and search

The model stays behind an AMAX AI service. The phone calls a staging Edge Function. The Groq key stays on the server. Current-information questions use Groq Browser Search, which is already the V2 staging search integration. JARVIS history stays in the local Room database and is not written to the V2 cloud chat tables.
