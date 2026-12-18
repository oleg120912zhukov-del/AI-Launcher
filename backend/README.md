# AI Launcher — AI backend

This folder contains a Cloudflare Worker that proxies chat requests to the OpenAI API. The provider key stays in Cloudflare and is never included in the Android APK or Git repository.

## Deploy from a phone

1. Open the Cloudflare dashboard in a browser and sign in.
2. Open **Workers & Pages**, create a Worker, and paste the contents of `worker.js`.
3. Deploy the Worker. Copy its public URL.
4. In the Worker settings, add the secret `OPENAI_API_KEY` using Cloudflare's Secrets interface. Never put the key in this repository, chat messages, or the Android app.
5. Add a plain-text variable `MODEL_NAME` if needed (default: `gpt-4o-mini`).
6. Add a Cloudflare rate-limiting rule for this Worker (for example, a conservative per-IP request limit) before sharing the endpoint.

## Endpoints

- `GET /health` — returns a small health status.
- `POST /chat` — accepts JSON: `{"messages":[{"role":"user","content":"Привет"}]}`.
- Successful chat response: `{"reply":"..." }`.

The Worker limits each request to 20 messages and 4,000 characters per message, and returns generic upstream errors rather than exposing provider details.

## Important

- Deploying this code does not automatically connect the Android app. The app-side client and endpoint settings are a separate step.
- The Worker endpoint is public. Configure Cloudflare rate limiting and usage alerts to reduce abuse and unexpected API charges.
- The OpenAI API may incur charges. Do not add a payment method unless the account owner understands and approves the costs. This project does not promise a free AI service.
- Keep the API key only in Cloudflare Worker secrets. Never commit it.
