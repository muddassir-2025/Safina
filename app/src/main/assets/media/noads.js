/* Runs before YouTube's own scripts and removes ads from the data its player receives. */
(function () {
  if (window.__safinaNoAds) return;
  window.__safinaNoAds = true;
  var AD_KEYS = ['adPlacements', 'adSlots', 'playerAds', 'adBreakHeartbeatParams'];
  function prune(data) {
    if (data && typeof data === 'object') {
      [data, data.playerResponse].forEach(function (part) {
        if (part && typeof part === 'object') AD_KEYS.forEach(function (key) { if (key in part) delete part[key]; });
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
