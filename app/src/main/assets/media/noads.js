/* Runs before YouTube's own scripts removes ads from the data its player receives, and keeps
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
      unsafe: about.isFamilySafe === false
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
})();
