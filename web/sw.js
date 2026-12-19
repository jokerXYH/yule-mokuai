const version = "yule-v1.0.0";
const files = [
  "./",
  "index.html",
  "style.css",
  "app.js",
  "games.js",
  "manifest.webmanifest",
  ..."app192 app512 world logo colors gems tower memo blocks snake green purple"
    .split(" ")
    .map((n) => n + ".png"),
];
self.oninstall = (e) =>
  e.waitUntil(
    caches
      .open(version)
      .then((c) =>
        c.addAll(files.map((f) => new Request(f, { cache: "reload" }))),
      ),
  );
self.onactivate = (e) =>
  e.waitUntil(
    caches
      .keys()
      .then((keys) =>
        Promise.all(
          keys
            .filter((k) => k.startsWith("yule-") && k !== version)
            .map((k) => caches.delete(k)),
        ),
      ),
  );
self.onmessage = (e) => {
  if (e.data === "activate") self.skipWaiting();
};
self.onfetch = (e) => {
  if (e.request.method === "GET")
    e.respondWith(
      caches
        .open(version)
        .then((c) => c.match(e.request))
        .then((r) => r || fetch(e.request)),
    );
};
