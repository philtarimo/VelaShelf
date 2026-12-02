// VelaShelf's TMDB proxy (Cloudflare Worker), for the "Popular on Netflix…" row of the top shelf.
//
// The app calls this worker instead of TMDB, so the TMDB token stays here as a secret and never
// ships in the APK. Paste this file into the worker's code editor in the Cloudflare dashboard.
//
// Settings (Workers & Pages → tmdb-proxy → Settings → Variables and Secrets):
//   TMDB_TOKEN  secret     TMDB's "API Read Access Token" (the long one)
//   APP_KEY     secret     the password VelaShelf sends in the X-App-Key header
//   POPULAR     plain text optional; "off" turns "Popular on …" off for everyone at once
//
// It only passes on the two lists VelaShelf uses (what's popular on a streaming service, series
// and films) with the few settings VelaShelf sends, so the token can't be used for anything else.

const ALLOWED_PATHS = new Set(["/3/discover/tv", "/3/discover/movie"]);
const ALLOWED_PARAMS = ["with_watch_providers", "watch_region", "sort_by", "language", "page"];

// Answers are kept for six hours and shared by every TV this worker serves, so TMDB sees a handful
// of requests however many people use VelaShelf. (Cloudflare's Cache API doesn't run on
// *.workers.dev addresses, so they're kept in the worker's own memory.)
const KEEP_MS = 6 * 60 * 60 * 1000;
const MAX_KEPT = 500;
const kept = new Map();

const json = (body, status = 200) =>
  new Response(body, {
    status,
    headers: { "Content-Type": "application/json", "Cache-Control": "public, max-age=21600" },
  });

export default {
  async fetch(request, env) {
    if (request.method !== "GET") return new Response("Method not allowed", { status: 405 });

    // The app's password. Without one set, nobody gets in.
    if (!env.APP_KEY || request.headers.get("X-App-Key") !== env.APP_KEY) {
      return new Response("Unauthorized", { status: 401 });
    }

    // The off switch: an empty list, which the app simply doesn't show.
    if ((env.POPULAR || "").toLowerCase() === "off") return json('{"results":[]}');

    const url = new URL(request.url);
    if (!ALLOWED_PATHS.has(url.pathname)) return new Response("Not found", { status: 404 });

    const tmdb = new URL("https://api.themoviedb.org" + url.pathname);
    for (const name of ALLOWED_PARAMS) {
      const value = url.searchParams.get(name);
      if (value) tmdb.searchParams.set(name, value.slice(0, 64));
    }
    if (!tmdb.searchParams.get("with_watch_providers")) return new Response("Bad request", { status: 400 });
    tmdb.searchParams.set("include_adult", "false");

    const key = tmdb.toString();
    const hit = kept.get(key);
    if (hit && Date.now() - hit.at < KEEP_MS) return json(hit.body);

    const res = await fetch(tmdb, {
      headers: { Authorization: `Bearer ${env.TMDB_TOKEN}`, Accept: "application/json" },
    });
    const body = await res.text();
    if (!res.ok) return json(body, res.status);

    kept.set(key, { at: Date.now(), body });
    if (kept.size > MAX_KEPT) kept.delete(kept.keys().next().value);
    return json(body);
  },
};
