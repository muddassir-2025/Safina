/* Runs before YouTube's own scripts: removes ads from the data its player receives, and keeps
   what the uploader said about each video for page.js. */
(function () {
  if (window.__safinaNoAds) return;
  window.__safinaNoAds = true;
  var AD_KEYS = ['adPlacements', 'adSlots', 'playerAds', 'adBreakHeartbeatParams'];
  var videos = window.__safinaVideos = {};
  function remember(part) {
    var details = part.videoDetails;
    if (!details || !details.videoId) return;
    var about = (part.microformat || {}).playerMicroformatRenderer || {};
    videos[details.videoId] = {
      title: details.title || '',
      tags: details.keywords || [],
      description: details.shortDescription || '',
      unsafe: about.isFamilySafe === false,
      channels: [about.ownerProfileUrl, details.channelId && '/channel/' + details.channelId],
      author: details.author || ''
    };
  }
  function prune(data) {
    if (data && typeof data === 'object') {
      [data, data.playerResponse].forEach(function (part) {
        if (!part || typeof part !== 'object') return;
        AD_KEYS.forEach(function (key) { if (key in part) delete part[key]; });
        remember(part);
      });
    }
    return data;
  }
  var parse = JSON.parse;
  JSON.parse = function () { return prune(parse.apply(this, arguments)); };
  var json = Response.prototype.json;
  Response.prototype.json = function () { return json.apply(this, arguments).then(prune); };
  var first;
  Object.defineProperty(window, 'ytInitialPlayerResponse', {
    configurable: true,
    get: function () { return first; },
    set: function (value) { first = prune(value); }
  });

  /* Thumbnails and channel pictures stay blurred until page.js hears from the app that they are fine. */
  var style = document.createElement('style');
  style.textContent = `
    img[src*="//i"][src*=".ytimg.com/"]:not([data-safina-ok]), img[src*="//yt3."]:not([data-safina-ok]), ytm-backstage-image-renderer img:not([data-safina-ok]) {
      filter: blur(22px) !important; clip-path: inset(0); }
    img[data-safina-ok] { transition: filter .28s ease-out; }
    .safina-wait { overflow: hidden !important; }
    .safina-wait::after { content: ''; position: absolute; inset: 0; pointer-events: none;
      background: linear-gradient(100deg, transparent 25%, rgba(255,255,255,.30) 50%, transparent 75%);
      transform: translateX(-100%); animation: safina-shimmer 1.2s ease-in-out .12s infinite; }
    @keyframes safina-shimmer { to { transform: translateX(100%); } }
    @media (prefers-reduced-motion: reduce) { .safina-wait::after { animation: none; } }
  `;
  if (document.documentElement) document.documentElement.appendChild(style);
  else {
    // Nothing exists yet this early; the style goes in with the first element.
    new MutationObserver(function (_, observer) {
      if (!document.documentElement) return;
      observer.disconnect();
      document.documentElement.appendChild(style);
    }).observe(document, { childList: true });
  }
})();
