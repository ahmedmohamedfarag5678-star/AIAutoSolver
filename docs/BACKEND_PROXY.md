# Optional Secure Backend Proxy Guide

If you plan to distribute the **AI Auto Solver** APK to other users, **never embed a Gemini API key inside the APK** (APKs can be decompiled).

Instead, configure the **Optional HTTPS Backend Proxy URL** inside the app's **Settings** dialog. The Android app sends the exact same JSON `generateContent` POST body (with inline base64 JPEG and `responseSchema`) to your HTTPS endpoint and expects either:
- The raw Gemini API JSON envelope (`{ "candidates": [...] }`), **OR**
- Just the extracted `SolveResponse` JSON object (`{ "language": "ar", "questions": [...] }`).

### Minimal Cloudflare Worker Example

```javascript
export default {
  async fetch(request, env) {
    if (request.method !== "POST") {
      return new Response("Method Not Allowed", { status: 405 });
    }

    // Add your own app authentication / rate-limiting check here!
    const body = await request.text();
    const model = env.GEMINI_MODEL || "gemini-2.5-flash-lite";
    const upstreamUrl =
      `https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent`;

    const res = await fetch(upstreamUrl, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-goog-api-key": env.GEMINI_API_KEY,
      },
      body,
    });

    const data = await res.text();
    return new Response(data, {
      status: res.status,
      headers: { "Content-Type": "application/json" },
    });
  },
};
```

Set `GEMINI_API_KEY` as a secret in your Worker/Cloud Function environment variables (never in source code), then enter your HTTPS Worker URL in the app's Settings screen.
