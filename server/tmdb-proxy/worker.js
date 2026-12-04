// VelaShelf's TMDB proxy (Cloudflare Worker), for "Popular on Netflix…", Search and "where to watch".
//
// The app calls this worker instead of TMDB, so the TMDB token stays here as a secret and never
// ships in the APK. Paste this file into the worker's code editor in the Cloudflare dashboard.
//
// Settings (Workers & Pages → tmdb-proxy → Settings → Variables and Secrets):
//   TMDB_TOKEN  secret     TMDB's "API Read Access Token" (the long one)
//   APP_KEY     secret     the password VelaShelf sends in the X-App-Key header
//   POPULAR     plain text optional; "off" turns "Popular on …" off for everyone at once
//   SEARCH      plain text optional; "off" turns title search (with where to watch and New Episode) off for everyone
//
// It only passes on what VelaShelf uses, with the few settings VelaShelf sends, so the token can't
// be used for anything else:
//   /3/discover/tv, /3/discover/movie          what's popular on a streaming service
//   /3/search/multi                            series and films matching what the viewer typed
//   /3/tv/{id}/watch/providers, /3/movie/{id}/watch/providers
//                                              which services carry a title (data from JustWatch)
//   /3/tv/{id}                                 a saved series' latest episode, for "New Episode"

const ROUTES = [
  { re: /^\/3\/discover\/(tv|movie)$/, kind: "popular", params: ["with_watch_providers", "watch_region", "sort_by", "language", "page"], needs: "with_watch_providers" },
  { re: /^\/3\/search\/multi$/, kind: "search", params: ["query", "language", "page"], needs: "query" },
  { re: /^\/3\/(tv|movie)\/\d{1,10}\/watch\/providers$/, kind: "search", params: [] },
  { re: /^\/3\/tv\/\d{1,10}$/, kind: "episodes", params: [] },
];

// Answers are kept and shared by every TV this worker serves, so TMDB sees a handful of requests
// however many people use VelaShelf. (Cloudflare's Cache API doesn't run on *.workers.dev
// addresses, so they're kept in the worker's own memory.) Searches change less often than you'd
// think, but are many and varied, so they're kept for less time.
const KEEP_MS = { popular: 6 * 60 * 60 * 1000, search: 60 * 60 * 1000, episodes: 3 * 60 * 60 * 1000 };
const MAX_KEPT = 1500;
const kept = new Map();

const json = (body, status = 200, maxAge = 21600) =>
  new Response(body, {
    status,
    headers: { "Content-Type": "application/json", "Cache-Control": `public, max-age=${maxAge}` },
  });

export default {
  async fetch(request, env) {
    if (request.method !== "GET") return new Response("Method not allowed", { status: 405 });

    // The app's password. Without one set, nobody gets in.
    if (!env.APP_KEY || request.headers.get("X-App-Key") !== env.APP_KEY) {
      return new Response("Unauthorized", { status: 401 });
    }

    const url = new URL(request.url);
    const route = ROUTES.find((r) => r.re.test(url.pathname));
    if (!route) return new Response("Not found", { status: 404 });

    // The off switches: an empty answer, which the app simply doesn't show.
    if (route.kind === "popular" && (env.POPULAR || "").toLowerCase() === "off") return json('{"results":[]}');
    if (route.kind !== "popular" && (env.SEARCH || "").toLowerCase() === "off") return json('{"results":[]}');

    const tmdb = new URL("https://api.themoviedb.org" + url.pathname);
    for (const name of route.params) {
      const value = url.searchParams.get(name);
      if (value) tmdb.searchParams.set(name, value.slice(0, 64));
    }
    if (route.needs && !tmdb.searchParams.get(route.needs)) return new Response("Bad request", { status: 400 });
    if (route.params.length) tmdb.searchParams.set("include_adult", "false");

    const key = tmdb.toString();
    const keepMs = KEEP_MS[route.kind];
    const hit = kept.get(key);
    if (hit && Date.now() - hit.at < keepMs) return json(hit.body, 200, keepMs / 1000);

    const res = await fetch(tmdb, {
      headers: { Authorization: `Bearer ${env.TMDB_TOKEN}`, Accept: "application/json" },
    });
    const body = await res.text();
    if (!res.ok) return json(body, res.status, 60);

    kept.set(key, { at: Date.now(), body });
    if (kept.size > MAX_KEPT) kept.delete(kept.keys().next().value);
    return json(body, 200, keepMs / 1000);
  },
};
