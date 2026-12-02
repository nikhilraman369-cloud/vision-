# FORGE

Nikhil's personal fitness coach, workout tracker, nutrition tracker and accountability partner. It is a lean bulk app: about 5 minutes a day.

- `index.html` is the whole app (HTML, CSS and vanilla JS in one file, no build step).
- `sw.js` is the tiny offline helper. Browsers only allow a service worker as a separate file, so it can't live inside `index.html`.

All data stays on the phone in IndexedDB. Use **Me → Export backup** regularly.

## Put it on your phone (free, about 2 minutes)

1. On GitHub open this repo → **Settings → Pages**.
2. Under "Build and deployment" choose **Deploy from a branch**, pick the branch with `index.html` and folder `/ (root)`, then click **Save**.
3. Wait about a minute, then open the link GitHub shows (`https://<user>.github.io/<repo>/`) on your phone.
4. Android (Chrome): ⋮ menu → **Install app / Add to Home screen**. iPhone (Safari): Share → **Add to Home Screen**.

Opening `index.html` straight from your downloads also works, but then install, offline mode and some YouTube embeds won't.

## Optional AI coach

Me → AI Coach: paste a Claude or Gemini API key. The key stays on the phone and is never put in backups. The app works fully without it.
