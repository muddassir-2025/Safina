/* Runs inside YouTube's pages in the Media tab. The app sets window.__safinaRules first:
   { search, home, shorts, posts, library }, all booleans, and window.__safinaGone:
   { channels, videos } that must not appear. Running it again only re-applies the rules. */
(function () {
  if (window.__safinaSync) { window.__safinaSync(); return; }

  var style = document.createElement('style');
  style.id = 'safina-media-style';
  style.textContent = `
    /* Recommendations, YouTube's own comments (Safina shows filtered ones), end screens and ads */
    ytm-watch-next-secondary-results-renderer, ytd-watch-next-secondary-results-renderer,
    ytd-watch-flexy #secondary,
    ytm-item-section-renderer[section-identifier="related"],
    ytm-item-section-renderer[section-identifier="watch-next-secondary-results"],
    ytm-single-column-watch-next-results-renderer ytm-item-section-renderer:has(ytm-video-with-context-renderer, ytm-compact-video-renderer, yt-lockup-view-model),
    ytm-watch yt-video-metadata-carousel-view-model,
    ytm-comments-entry-point-header-renderer, ytm-comment-section-renderer,
    ytm-watch ytm-item-section-renderer:has(comments-entry-point-teaser-view-model, yt-comments-entry-point-message-view-model),
    ytm-comment-thread-renderer, ytm-engagement-panel-section-list-renderer:not(.engagement-panel-playlist),
    ytm-promoted-video-renderer, ytm-promoted-sparkles-web-renderer, ytm-promoted-sparkles-text-search-renderer,
    ytm-companion-slot, ytm-companion-slot-renderer, ytm-companion-ad-renderer, ytm-paid-content-overlay-renderer,
    ad-slot-renderer, ytm-ad-slot-renderer, ytm-in-feed-ad-layout-renderer, #player-ads, #masthead-ad,
    :is(ytm-rich-item-renderer, ytm-rich-section-renderer, ytm-item-section-renderer):has(> ad-slot-renderer, > ytm-ad-slot-renderer, > lazy-list > ad-slot-renderer:only-child),
    .ytp-ad-overlay-container, .ytp-ad-player-overlay, .ytp-ad-player-overlay-layout, .ytp-ad-image-overlay,
    ytm-statement-banner-renderer, ytm-chip-cloud-renderer, ytm-explore-shelf-renderer,
    /* Recommended searches: under the search field, and between results and on Home */
    .ytSearchboxComponentSuggestionsContainer, yt-searchbox [role="listbox"], ytm-searchbox [role="listbox"],
    ytm-search-suggestions, ytm-search-history, ytm-search-refinement-card-renderer,
    :is(ytm-horizontal-card-list-renderer, ytm-rich-section-renderer, ytm-shelf-renderer):has(ytm-search-refinement-card-renderer, a[href^="/results"]),
    .ytp-ce-element, .ytp-endscreen-content, .ytp-pause-overlay,
    /* YouTube's own navigation; the app's menu replaces it */
    ytm-pivot-bar-renderer, ytd-guide-renderer, ytd-mini-guide-renderer, ytd-topbar-logo,
    /* Shorts appear only where they come from channels the user chose */
    html:not(.safina-own) ytm-reel-shelf-renderer,
    html:not(.safina-own) ytm-shorts-shelf-renderer,
    html:not(.safina-own) ytm-shorts-lockup-view-model,
    html:not(.safina-own) :is(ytm-rich-section-renderer, ytm-item-section-renderer):has(> ytm-reel-shelf-renderer, > ytm-shorts-shelf-renderer, > grid-shelf-view-model ytm-shorts-lockup-view-model),
    html:not(.safina-own) grid-shelf-view-model:has(ytm-shorts-lockup-view-model),
    html.safina-no-posts :is(ytm-backstage-post-thread-renderer, ytm-backstage-post-renderer, ytm-post-renderer, ytm-shared-post-renderer),
    html.safina-no-posts :is(ytm-rich-section-renderer, ytm-rich-item-renderer):has(ytm-backstage-post-thread-renderer, ytm-backstage-post-renderer, ytm-post-renderer, ytm-shared-post-renderer),
    html.safina-no-posts yt-tab-shape[tab-title="Posts"],
    html.safina-no-search ytd-searchbox,
    html.safina-no-search ytm-search-button-renderer,
    html.safina-no-search ytm-searchbox,
    html.safina-no-search yt-searchbox,
    html.safina-no-search ytm-search-history,
    html.safina-no-search button[aria-label*="Search" i],
    html.safina-no-search a[aria-label*="Search" i],
    html.safina-no-search a[href^="/results"],
    yt-shorts-suggested-action-view-model,
    html.safina-short button-view-model:has(button[aria-label*="comment" i]) { display: none !important; }
    ytm-watch ytm-single-column-watch-next-results-renderer { min-height: 55vh !important; }
    ytm-watch #player-container, ytm-watch ytm-player { background: #000 !important; }
    /* The page runs under the floating bar; this keeps its last row reachable */
    html:not(.safina-short) body { padding-bottom: 130px !important; }
    html.safina-short .ytReelPlayerOverlayViewModelHorizontalContainer { transform: translateY(-96px); }
    html.safina-short shorts-page, html.safina-short shorts-page * { touch-action: none !important; }
    /* A playing playlist: its last video, and the strip that reopens the list, stay above the floating bar */
    .engagement-panel-playlist .engagement-panel-content-wrapper { padding-bottom: 120px !important; }
    ytm-playlist-engagement-panel > [class*="playlist-entrypoint"] { background: none !important; }
    ytm-playlist-panel-entry-point { bottom: 112px !important; }
    /* Three-dot options open above the floating bar */
    bottom-sheet-container .ytSpecBottomSheetLayoutHost { bottom: 108px !important; }
    /* Placed by script between the logo and the buttons, where a channel page repeats its name */
    #safina-icons { position: absolute; left: 50%; top: 0; transform: translateX(-50%); display: flex; z-index: 2; }
    #safina-icons.searching { display: none; }
    header.mobile-topbar-header:has(#safina-icons) .mobile-topbar-title { visibility: hidden; }
    /* Under the cover they keep their space, or YouTube would load more and more results */
    [data-safina-explicit], html:not(.safina-covered) [data-safina-bad] { display: none !important; }
    #safina-cover { display: none; position: fixed; left: 0; right: 0; top: 48px; bottom: 0; z-index: 1000; padding: 35vh 32px 0;
      text-align: center; font: 500 16px/1.5 Roboto, sans-serif; background: #000; color: #f1f1f1; }
    #safina-cover .spinner { width: 34px; height: 34px; margin: 0 auto 16px; border-radius: 50%; border: 3px solid rgba(255,255,255,.18);
      border-top-color: #f1f1f1; animation: safina-spin .9s linear infinite; }
    @keyframes safina-spin { to { transform: rotate(360deg); } }
    html.safina-covered #safina-cover { display: block; }
    #safina-count { position: fixed; top: 56px; right: 10px; z-index: 900; padding: 4px 10px; border-radius: 12px; pointer-events: none;
      background: rgba(0,0,0,.42); color: rgba(255,255,255,.92); font: 500 12px/16px Roboto, sans-serif;
      -webkit-backdrop-filter: blur(8px); backdrop-filter: blur(8px); }
    #safina-count[hidden], html.safina-covered #safina-count { display: none; }
    html.safina-checking #video-preview-portal { visibility: hidden !important; }
    #safina-report { display: flex; align-items: center; gap: 12px; width: 100%; height: 48px; padding: 0 12px; border: 0; background: none;
      color: inherit; font: 400 16px/22px Roboto, sans-serif; text-align: start; }
    #safina-report svg { width: 24px; height: 24px; fill: currentColor; flex: none; }
    /* YouTube measured the menu before this row was added */
    .ytSpecBottomSheetLayoutContentWrapper:has(#safina-report) { max-height: 60vh !important; }
    .safina-icon { width: 40px; height: 48px; padding: 12px 8px; border: 0; background: none; color: inherit; flex: none; opacity: .5; position: relative; }
    .safina-icon.on { opacity: 1; }
    .safina-icon.on::after { content: ''; position: absolute; left: 12px; right: 12px; bottom: 5px; height: 2.5px; border-radius: 2px; background: currentColor; }
    .safina-icon svg { width: 24px; height: 24px; display: block; fill: currentColor; }
    /* Description and comments under a video */
    #safina-about { padding: 4px 12px 8px; font: 400 14px/21px Roboto, sans-serif; color: #0f0f0f; }
    #safina-about[data-dark] { color: #f1f1f1; }
    #safina-about button { border: 0; color: inherit; font: 500 14px/20px Roboto, sans-serif; }
    #safina-about .tabs { display: flex; gap: 8px; }
    #safina-about .tabs button { flex: 1; padding: 10px; border-radius: 12px; background: rgba(128,128,128,.16); }
    #safina-about .tabs button[aria-expanded="true"] { background: rgba(128,128,128,.38); }
    #safina-about .box { padding: 14px 4px 0; }
    #safina-about .text { white-space: pre-wrap; overflow-wrap: anywhere; user-select: text; -webkit-user-select: text; }
    #safina-about .comment { padding: 0 0 16px; }
    #safina-about .who { font-size: 12px; line-height: 18px; opacity: .65; }
    #safina-about .replies { padding: 10px 0 0 16px; }
    #safina-about .replies .comment { padding-bottom: 12px; }
    #safina-about .more { padding: 8px 0; background: none; color: #3ea6ff; }
    #safina-about a { color: #3ea6ff; }
    html.safina-no-home #safina-home, html.safina-no-library #safina-library { display: none; }
  `;
  (document.head || document.documentElement).appendChild(style);

  function rules() { return window.__safinaRules || {}; }
  function shortId(path) { return path.indexOf('/shorts/') === 0 ? path.split('/')[2] || null : null; }
  function isOwnList(path) {
    return /^\/(feed\/subscriptions|feed\/channels|@|channel\/|c\/|user\/)/.test(path);
  }

  var ICONS = [
    ['safina-home', 'Home', 'M12 3 3 10.2V21h6.5v-6h5v6H21V10.2z'],
    ['safina-subs', 'Subscriptions', 'M5 3h14v1.8H5zM3 6.6h18v1.8H3zM2 10.2h20V21H2zm8 2.4v6l5.2-3z'],
    ['safina-library', 'Library', 'M4 6H2v16h16v-2H4zM22 2H6v16h16zM11.5 14V6l6 4z'],
    ['safina-gear', 'Media settings', 'M19.14 12.94c.04-.3.06-.61.06-.94s-.02-.64-.07-.94l2.03-1.58a.49.49 0 0 0 .12-.61l-1.92-3.32a.49.49 0 0 0-.59-.22l-2.39.96a7.03 7.03 0 0 0-1.62-.94l-.36-2.54a.48.48 0 0 0-.48-.41h-3.84a.47.47 0 0 0-.47.41l-.36 2.54c-.59.24-1.13.57-1.62.94l-2.39-.96a.48.48 0 0 0-.59.22L2.74 8.87c-.12.21-.08.47.12.61l2.03 1.58c-.05.3-.09.63-.09.94s.02.64.07.94l-2.03 1.58a.49.49 0 0 0-.12.61l1.92 3.32c.12.22.37.29.59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36 2.54c.05.24.24.41.48.41h3.84c.24 0 .44-.17.47-.41l.36-2.54c.59-.24 1.13-.56 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32a.48.48 0 0 0-.12-.61l-2.01-1.58zM12 15.6a3.6 3.6 0 1 1 0-7.2 3.6 3.6 0 0 1 0 7.2z']
  ];
  function addIcons() {
    var logo = document.querySelector('ytm-home-logo');
    var group = document.getElementById('safina-icons');
    if (!logo) {
      // The open search field replaces the logo.
      if (group) group.remove();
      return;
    }
    if (!group) {
      var svgNs = 'http://www.w3.org/2000/svg';
      group = document.createElement('div');
      group.id = 'safina-icons';
      ICONS.forEach(function (icon) {
        var button = document.createElement('button');
        button.id = icon[0];
        button.className = 'safina-icon';
        button.setAttribute('aria-label', icon[1]);
        var svg = document.createElementNS(svgNs, 'svg');
        svg.setAttribute('viewBox', '0 0 24 24');
        var path = document.createElementNS(svgNs, 'path');
        path.setAttribute('d', icon[2]);
        path.setAttribute('fill-rule', 'evenodd');
        svg.appendChild(path);
        button.appendChild(svg);
        group.appendChild(button);
      });
      logo.insertAdjacentElement('afterend', group);
    }
    // The open search field needs the same space.
    var bar = logo.parentElement;
    var searching = [].some.call(bar.querySelectorAll('yt-searchbox, ytm-searchbox, .search-bar, input'), function (field) {
      return field.offsetWidth > 60;
    });
    group.classList.toggle('searching', searching);
    // The header is dark over a video even in light mode; follow YouTube's own buttons.
    var content = bar.querySelector('.mobile-topbar-header-content');
    if (content) group.style.color = getComputedStyle(content.querySelector('button') || content).color;
    // Between the middle of the screen and the middle of the free space beside the logo.
    var header = bar.getBoundingClientRect(), middle = header.width / 2;
    var buttons = [].map.call(content ? content.querySelectorAll(':scope > :not(.mobile-topbar-title)') : [], function (b) { return b.getBoundingClientRect(); })
      .filter(function (r) { return r.width > 0; });
    if (buttons.length && header.width > 0) {
      var from = logo.getBoundingClientRect().right, to = Math.min.apply(null, buttons.map(function (r) { return r.left; }));
      // A third of the way from the one middle to the other: exactly either of them looks off.
      middle += Math.max(0, Math.min((from + to) / 2, to - group.offsetWidth / 2) - header.left - middle) / 3;
    }
    var place = header.width > 0 ? Math.round(middle) + 'px' : '50%';
    if (group.style.left !== place) group.style.left = place;
    function mark(id, on) { document.getElementById(id).classList.toggle('on', on); }
    mark('safina-home', location.pathname === '/');
    mark('safina-subs', location.pathname.indexOf('/feed/subscriptions') === 0);
    mark('safina-gear', /^\/(select_site|account|settings)/.test(location.pathname));
    mark('safina-library', /^\/feed\/(library|you|history|playlists)/.test(location.pathname));
  }

  /* ---------------- description and comments ---------------- */

  function make(tag, className, text) {
    var e = document.createElement(tag);
    if (className) e.className = className;
    if (text) e.textContent = text;
    return e;
  }
  /** Every value of [key] inside [data], without looking further into what was found. */
  function collect(data, key, found) {
    found = found || [];
    if (data && typeof data === 'object') Object.keys(data).forEach(function (k) {
      if (k === key) found.push(data[k]); else collect(data[k], key, found);
    });
    return found;
  }
  function plainText(text) {
    if (!text) return '';
    return text.simpleText || (text.runs || []).map(function (run) { return run.text || ''; }).join('');
  }
  function tokenOf(item) {
    var command = item && collect(item, 'continuationCommand')[0];
    return command && command.token;
  }

  /* Restricted Mode makes YouTube leave out all comments. They are asked for here without the
     user's account or cookies, shown as plain text, and pass the same word filter as titles. */
  function askYouTube(body) {
    var version;
    try { version = window.ytcfg.get('INNERTUBE_CONTEXT').client.clientVersion; } catch (e) {}
    body.context = { client: { clientName: 'MWEB', clientVersion: version || '2.20261218.00.00', hl: document.documentElement.lang || 'en' } };
    return fetch('/youtubei/v1/next?prettyPrint=false', {
      method: 'POST', credentials: 'omit', headers: { 'content-type': 'application/json' }, body: JSON.stringify(body)
    }).then(function (r) { if (!r.ok) throw new Error(r.status); return r.json(); });
  }
  function commentsToken(id) {
    return askYouTube({ videoId: id }).then(function (data) {
      var panel = (data.engagementPanels || []).map(function (p) { return p.engagementPanelSectionListRenderer || {}; })
        .filter(function (p) { return /comment/.test(p.panelIdentifier || ''); })[0];
      return panel && tokenOf(collect(panel, 'continuationItemRenderer')[0] || panel);
    });
  }
  function showComment(comment, replies) {
    var author = plainText(comment.authorText), text = plainText(comment.contentText);
    if (!text || explicit(text) || explicit(author)) return null;
    var box = make('div', 'comment'), likes = plainText(comment.voteCount);
    box.appendChild(make('div', 'who', [author, plainText(comment.publishedTimeText), likes && likes !== '0' && likes + ' likes'].filter(Boolean).join('  ·  ')));
    box.appendChild(make('div', 'text', text));
    var token = replies && tokenOf(collect(replies, 'continuationItemRenderer')[0]);
    if (token) {
      var count = comment.replyCount, list = make('div', 'replies');
      moreButton(box, count ? count + (count === 1 ? ' reply' : ' replies') : 'Replies', token, list);
      box.appendChild(list);
    }
    return box;
  }
  /** Loads the next comments into [list] when tapped. */
  function moreButton(parent, label, token, list) {
    var button = make('button', 'more', label);
    button.addEventListener('click', function () {
      button.disabled = true;
      button.textContent = 'Loading…';
      loadComments(token, list).then(function () { button.remove(); }, function () {
        button.disabled = false;
        button.textContent = "Couldn't load. Try again";
      });
    });
    parent.appendChild(button);
  }
  function loadComments(token, list) {
    return askYouTube({ continuation: token }).then(function (data) {
      var shown = 0, next = null;
      collect(data, 'continuationItems').forEach(function (items) {
        items.forEach(function (item) {
          var thread = item.commentThreadRenderer;
          var comment = thread ? thread.comment && thread.comment.commentRenderer : item.commentRenderer;
          if (item.continuationItemRenderer) next = tokenOf(item.continuationItemRenderer);
          var box = comment && showComment(comment, thread && thread.replies);
          if (box) { list.appendChild(box); shown++; }
        });
      });
      if (next) moreButton(list, 'Show more', next, list);
      return shown;
    });
  }
  function fillComments(box, id) {
    box.textContent = 'Loading comments…';
    commentsToken(id).then(function (token) {
      if (!token) { box.textContent = 'This video has no comments.'; return; }
      var list = make('div');
      return loadComments(token, list).then(function (shown) {
        box.textContent = '';
        if (shown || list.children.length) box.appendChild(list); else box.textContent = 'This video has no comments.';
      });
    }).catch(function () {
      box.textContent = '';
      var retry = make('button', 'more', "Couldn't load the comments. Try again");
      retry.addEventListener('click', function () { fillComments(box, id); });
      box.appendChild(retry);
    });
  }
  function fillDescription(box, id) {
    var video = (window.__safinaVideos || {})[id];
    var text = make('div', 'text'), written = video ? video.description : '', at = 0;
    // Times jump to that moment; addresses stay plain text.
    written.replace(/(?:^|[\s(\[])((?:(\d{1,2}):)?(\d{1,2}):(\d{2}))(?![\d:])/g, function (all, time, h, m, s, start) {
      start += all.length - time.length;
      text.appendChild(document.createTextNode(written.slice(at, start)));
      var link = make('a', '', time);
      link.addEventListener('click', function () {
        var player = document.querySelector('.html5-video-player video, video');
        if (player) player.currentTime = (+h || 0) * 3600 + +m * 60 + +s;
      });
      text.appendChild(link);
      at = start + time.length;
      return all;
    });
    text.appendChild(document.createTextNode(written.slice(at) || (at ? '' : 'This video has no description.')));
    box.textContent = '';
    box.appendChild(text);
  }
  function openAbout(part, only) {
    var about = document.getElementById('safina-about');
    if (!about) return;
    var id = about.dataset.video;
    var open = only || about.dataset.open !== part ? part : '';
    about.dataset.open = open;
    ['description', 'comments'].forEach(function (name) {
      about.querySelector('[data-tab="' + name + '"]').setAttribute('aria-expanded', String(name === open));
      about.querySelector('[data-box="' + name + '"]').hidden = name !== open;
    });
    var box = open && about.querySelector('[data-box="' + open + '"]');
    if (box && !box.firstChild) (open === 'comments' ? fillComments : fillDescription)(box, id);
  }
  function addAbout() {
    var id = location.pathname === '/watch' && new URLSearchParams(location.search).get('v');
    var about = document.getElementById('safina-about');
    var info = id && document.querySelector('ytm-watch ytm-slim-video-metadata-section-renderer');
    if (about && (!info || about.dataset.video !== id)) { about.remove(); about = null; }
    if (!info) return;
    if (!about) {
      about = make('div');
      about.id = 'safina-about';
      about.dataset.video = id;
      var tabs = make('div', 'tabs');
      about.appendChild(tabs);
      [['description', 'Description'], ['comments', 'Comments']].forEach(function (part) {
        var button = make('button', '', part[1]), box = make('div', 'box');
        button.dataset.tab = part[0];
        button.setAttribute('aria-expanded', 'false');
        button.addEventListener('click', function () { openAbout(part[0]); });
        tabs.appendChild(button);
        box.dataset.box = part[0];
        box.hidden = true;
        about.appendChild(box);
      });
    }
    if (info.nextElementSibling !== about) info.insertAdjacentElement('afterend', about);
    // YouTube's page can be dark while the app is light, so its own text decides.
    var light = getComputedStyle(info).color.match(/\d+/g);
    about.toggleAttribute('data-dark', !!light && +light[0] > 128);
  }

  /* ---------------- Home, Subscriptions and Library ---------------- */

  /** YouTube's own (hidden) buttons change the page without loading everything again. */
  function goInPage(path) {
    var tab = document.querySelector('ytm-pivot-bar-renderer ' +
      (path === '/' ? '.pivot-w2w' : path === '/feed/library' ? '.pivot-you' : '.pivot-subs'));
    if (!tab) { location.href = path; return; }
    var before = location.href;
    tab.click();
    setTimeout(function () { if (location.href === before) location.href = path; }, 2500);
  }

  /* ---------------- Shorts: one at a time, from the list they were opened in ---------------- */

  var locked = shortId(location.pathname);

  function savedList() {
    try { return JSON.parse(sessionStorage.getItem('safinaShorts')) || []; } catch (e) { return []; }
  }
  function saveList() {
    var ids = [];
    document.querySelectorAll('a[href*="/shorts/"]').forEach(function (a) {
      if (a.closest('[data-safina-explicit], [data-safina-bad]')) return;
      var id = shortId(new URL(a.href, location.href).pathname);
      if (id && ids.indexOf(id) < 0) ids.push(id);
    });
    try { sessionStorage.setItem('safinaShorts', JSON.stringify(ids)); } catch (e) {}
  }
  function step(by) {
    var ids = savedList(), at = ids.indexOf(locked);
    if (at < 0 || !ids[at + by]) return;
    location.replace('/shorts/' + ids[at + by]);
  }

  var startX = 0, startY = 0, swiping = false;
  function onTouch(e) {
    if (!shortId(location.pathname)) return;
    var t = e.changedTouches[0];
    if (e.type === 'touchstart') { startX = t.clientX; startY = t.clientY; swiping = false; return; }
    var dx = t.clientX - startX, dy = t.clientY - startY;
    if (e.type === 'touchmove' && !swiping && Math.abs(dy) > 8 && Math.abs(dy) > Math.abs(dx)) swiping = true;
    if (!swiping) return;
    // YouTube must not see the swipe, or it would go to its own next Short.
    if (e.cancelable) e.preventDefault();
    e.stopImmediatePropagation();
    if (e.type === 'touchend') {
      swiping = false;
      if (Math.abs(dy) > 60) step(dy < 0 ? 1 : -1);
    }
  }
  ['touchstart', 'touchmove', 'touchend'].forEach(function (type) {
    window.addEventListener(type, onTouch, { capture: true, passive: false });
  });
  ['wheel', 'keydown'].forEach(function (type) {
    window.addEventListener(type, function (e) {
      if (!shortId(location.pathname)) return;
      if (type === 'keydown' && !/^(Arrow(Up|Down)|Page(Up|Down))$/.test(e.key)) return;
      e.preventDefault();
      e.stopImmediatePropagation();
    }, { capture: true, passive: false });
  });

  /* ---------------- explicit content ---------------- */

  var CARDS = 'ytm-rich-item-renderer, ytm-video-with-context-renderer, ytm-compact-video-renderer, ytm-media-item, ' +
    'ytm-video-card-renderer, ytm-shorts-lockup-view-model, yt-lockup-view-model, ytm-playlist-video-renderer, ' +
    'ytm-playlist-panel-video-renderer, ytm-playlist-card-renderer, ytm-compact-playlist-renderer, ytm-compact-channel-renderer, ' +
    'ytm-channel-renderer, ytm-channel-list-item-renderer, ytm-channel-list-sub-menu-avatar-renderer, ytm-backstage-post-thread-renderer, ytm-post-renderer, ytm-compact-radio-renderer, ' +
    'yt-searchbox [role="option"], yt-searchbox [class*="uggestion"] li, ytm-search-suggestions li';
  var explicit = window.__safinaExplicit || function () { return false; };
  var womenMusic = window.__safinaWomenMusic || function () { return false; };
  var checked = new WeakMap();

  function hideExplicit() {
    document.querySelectorAll(CARDS).forEach(function (card) {
      // Cards are reused for other videos while scrolling.
      var text = card.textContent;
      if (checked.get(card) === text) return;
      checked.set(card, text);
      var labels = [].map.call(card.querySelectorAll('[aria-label]'), function (e) { return e.getAttribute('aria-label'); });
      var isVideo = !card.matches('ytm-backstage-post-thread-renderer, ytm-post-renderer') && card.querySelector('a[href*="/watch?"], a[href*="/shorts/"]');
      card.toggleAttribute('data-safina-explicit', explicit(text) || !!isVideo && womenMusic(text) || labels.some(function (label) { return explicit(label); }));
    });
  }

  /* Pictures: the app scores each thumbnail from 0 (fine) to 1 (explicit). */

  var HIDE = 0.4, DOUBTFUL = 0.2, AT_ONCE = 6;
  // A channel's picture decides about the channel, and when it is very clear also about its videos.
  var HIDE_CHANNEL = 0.5, HIDE_ITS_VIDEOS = 0.8;
  var PICTURES = 'img[src*="//i"][src*=".ytimg.com/"], img[src*="//yt3."], ytm-backstage-image-renderer img';
  var suspicious = window.__safinaSuspicious || function () { return false; };
  var scores = new Map(), asked = new Map(), waiting = 0;

  function thumbnail(id, short) {
    return { id: id, key: id + (short ? 's' : ''), url: 'https://i.ytimg.com/vi/' + id + '/mqdefault.jpg', short: short };
  }
  function thumbnailOf(img) {
    var src = img.getAttribute('src') ? img.src : '';
    var icon = src.match(/^(https:\/\/yt3\.[^=]+)=s\d+-c/);
    if (icon) return { key: icon[1], url: icon[1] + '=s240-c-k-c0x00ffffff-no-rj', short: false, icon: true };
    var m = src.match(/ytimg\.com\/\w+\/([\w-]{11})\/([^?]+)/);
    // Playlist covers and pictures in posts
    if (!m) return /^https:/.test(src) ? { key: src, url: src, short: false } : null;
    var short = /^(oar|frame)/.test(m[2]) || !!img.closest('a[href*="/shorts/"], ytm-shorts-lockup-view-model');
    // A video can have several thumbnails; those are checked as shown.
    return /custom/.test(m[2]) && !short ? { key: m[1] + '/' + m[2], url: src, short: false } : thumbnail(m[1], short);
  }
  function linkedThumbnail(card) {
    var a = card.querySelector('a[href*="/watch?"], a[href*="/shorts/"]');
    var m = a && a.getAttribute('href').match(/(\/shorts\/|[?&]v=)([\w-]{11})/);
    // Shorts outside channels and subscriptions are never shown, so they aren't checked.
    if (!m || (m[1] === '/shorts/' && !(rules().shorts && isOwnList(location.pathname)))) return null;
    return thumbnail(m[2], m[1] === '/shorts/');
  }

  /* Channels hidden for everyone, and videos this user reported. */
  function channelKey(href) {
    var m = String(href || '').replace(/^(https?:)?\/\/(www\.|m\.)?youtube\.com/, '').match(/^\/(?:channel\/(UC[\w-]{22})|(@[^\/?#]+))/);
    if (!m) return null;
    if (m[1]) return m[1];
    try { return decodeURIComponent(m[2]).toLowerCase(); } catch (e) { return null; }
  }
  var gone = { channels: new Set(), videos: new Set() }, goneFrom = null;
  function loadGone() {
    if (window.__safinaGone === goneFrom) return;
    goneFrom = window.__safinaGone;
    gone = { channels: new Set(goneFrom.channels), videos: new Set(goneFrom.videos) };
  }
  function isGone(card) {
    if (gone.channels.size && [].some.call(card.querySelectorAll('a[href*="/@"], a[href*="/channel/"]'), function (a) {
      return gone.channels.has(channelKey(a.getAttribute('href')));
    })) return true;
    return gone.videos.size && [].some.call(card.querySelectorAll('a[href*="/watch?"], a[href*="/shorts/"]'), function (a) {
      var m = a.getAttribute('href').match(/(?:\/shorts\/|[?&]v=)([\w-]{11})/);
      return m && gone.videos.has(m[1]);
    });
  }
  /** The channels of the open page: a channel itself, or the one a video belongs to. */
  function pageChannels() {
    var own = channelKey(location.pathname), picture = current();
    var video = picture && (window.__safinaVideos || {})[picture.id];
    return (own ? [own] : video ? video.channels.map(channelKey) : []).filter(Boolean);
  }

  function isBad(score, text) { return score >= HIDE || (score >= DOUBTFUL && suspicious(text)); }

  function ask(wanted) {
    if (!window.safinaThumbs || waiting >= AT_ONCE) return;
    // Nearest to the screen first, so what the user looks at clears first.
    wanted.forEach(function (w) {
      var box = w.element ? w.element.getBoundingClientRect() : { top: 0, bottom: 0 };
      if (!w.element && w.distance) return;
      w.distance = box.top > innerHeight ? box.top - innerHeight : box.bottom < 0 ? 400 - box.bottom : 0;
      if (w.icon) w.distance += 500;
    });
    wanted.sort(function (a, b) { return a.distance - b.distance; });
    wanted.some(function (w) {
      if (scores.has(w.key) || asked.get(w.key) >= 3 || asked.get(w.key) < 0) return false;
      // What the page keeps but doesn't show, such as random Shorts and recommendations, needs no check.
      if (w.element && w.element.checkVisibility && !w.element.checkVisibility()) return false;
      // Negative while on its way.
      asked.set(w.key, -1 - (asked.get(w.key) || 0));
      waiting++;
      window.safinaThumbs.postMessage(JSON.stringify({ key: w.key, url: w.url, short: w.short }));
      return waiting >= AT_ONCE;
    });
  }
  if (window.safinaThumbs) {
    window.safinaThumbs.onmessage = function (e) {
      var answer = JSON.parse(e.data);
      waiting--;
      asked.set(answer.key, -(asked.get(answer.key) || -1));
      if (answer.score >= 0) scores.set(answer.key, answer.score);
      schedule();
    };
  }

  /* A search is judged by its first results together, and by a few of its Shorts, which are not shown
     themselves but tell a lot about what the words lead to. Mostly bad: no results. Otherwise the
     bad ones are left out and the rest is shown. */
  var JUDGED_VIDEOS = 15, JUDGED_SHORTS = 5, JUDGE_MS = 6000;
  // Some searches bring a handful of videos and dozens of Shorts.
  var JUDGED_SHORTS_ALONE = 8;
  var search = { address: null }, lastResults = '', verdicts = new Map();
  /** The videos decide: no results only when most of them are bad, otherwise just those are left out.
      Shorts are where explicit searches show first, so when most of them are bad a third of the videos is enough. */
  function mostlyBad(badVideos, videos, badShorts, shorts) {
    if (videos >= 8) return badVideos > videos / (shorts >= 3 && badShorts > shorts / 2 ? 3 : 2);
    // Too few videos to decide alone: Shorts help, and a video counts twice.
    return badVideos + badShorts >= 4 && 2 * badVideos + badShorts > (2 * videos + shorts) / 2;
  }
  function judgeSearch(wanted) {
    var query = new URLSearchParams(location.search);
    if (!/^\/results/.test(location.pathname) || !(query.get('search_query') || query.get('query'))) {
      search = { address: null };
      return false;
    }
    if (search.address !== location.search) {
      var known = verdicts.get(location.search);
      search = {
        address: location.search, opened: Date.now(), old: lastResults,
        decided: known === 'show' || !window.safinaThumbs, refused: known === 'refuse'
      };
    }
    if (search.refused) return true;
    var now = Date.now(), first = [], flags = [], shorts = [];
    function add(list, picture, text, bad) {
      list.push(picture.key);
      flags.push(bad ? 'bad' : !scores.has(picture.key) ? 'open' : isBad(scores.get(picture.key), text) ? 'bad' : 'fine');
    }
    document.querySelectorAll(CARDS).forEach(function (card) {
      var picture = first.length < JUDGED_VIDEOS && !card.parentElement.closest(CARDS) && linkedThumbnail(card);
      if (picture) add(first, picture, card.textContent, card.matches('[data-safina-bad], [data-safina-explicit]'));
    });
    var limit = first.length < 8 ? JUDGED_SHORTS_ALONE : JUDGED_SHORTS;
    document.querySelectorAll('ytm-shorts-lockup-view-model a[href*="/shorts/"], ytm-reel-item-renderer a[href*="/shorts/"]').forEach(function (a) {
      var id = shortId(new URL(a.href, location.href).pathname), picture = id && thumbnail(id, true);
      if (!picture || shorts.length >= limit || shorts.indexOf(picture.key) >= 0) return;
      var card = a.closest('ytm-shorts-lockup-view-model, ytm-reel-item-renderer');
      add(shorts, picture, card.textContent, explicit(card.textContent) || womenMusic(card.textContent));
      picture.distance = innerHeight * 1.5; // After the first videos.
      wanted.push(picture);
    });
    // A search can start with Shorts only.
    var results = first.concat(shorts).join();
    // The previous search's results stay on the page until the new ones arrive.
    if (!search.decided && (!results || (results === search.old && now - search.opened < 4000))) {
      if (now - search.opened > JUDGE_MS + 2000) search.decided = true;
      return !search.decided;
    }
    lastResults = results;
    function count(list, kind) { return list.filter(function (flag) { return flag === kind; }).length; }
    var videoFlags = flags.slice(0, first.length), shortFlags = flags.slice(first.length);
    if (mostlyBad(count(videoFlags, 'bad'), first.length, count(shortFlags, 'bad'), shorts.length)) {
      search.refused = true;
      verdicts.set(search.address, 'refuse');
      return true;
    }
    search.shown = search.shown || now;
    // Enough is known once refusing is impossible, or all that came in the first moments was checked.
    var open = count(flags, 'open'), openVideos = count(videoFlags, 'open');
    var safe = first.length >= JUDGED_VIDEOS && !count(shortFlags, 'open') && !mostlyBad(
      count(videoFlags, 'bad') + openVideos, first.length, count(shortFlags, 'bad'), shorts.length);
    if (safe || (!open && now - search.shown > 900) || now - search.shown > JUDGE_MS) search.decided = true;
    if (search.decided && !open) verdicts.set(search.address, 'show');
    // Until then a loading screen covers the page, so results don't flicker away one by one.
    return !search.decided;
  }

  function checkThumbnails() {
    var wanted = [], badCards = new Set(), ok = [];
    document.querySelectorAll(PICTURES).forEach(function (img) {
      var picture = thumbnailOf(img);
      if (!picture) return;
      var score = scores.get(picture.key), card = img.closest(CARDS);
      while (card && card.parentElement.closest(CARDS)) card = card.parentElement.closest(CARDS);
      if (score === undefined) {
        img.removeAttribute('data-safina-ok');
        picture.element = img;
        wanted.push(picture);
        if (!picture.icon) wait(img, true);
      } else if (picture.icon && score < HIDE_CHANNEL) ok.push(img);
      else if (picture.icon) {
        img.removeAttribute('data-safina-ok');
        if (card && (score >= HIDE_ITS_VIDEOS || !linkedThumbnail(card))) badCards.add(card);
      } else if (isBad(score, card ? card.textContent : document.title)) {
        img.removeAttribute('data-safina-ok');
        wait(img, false);
        if (card) badCards.add(card);
      } else ok.push(img);
    });
    // Cards whose picture hasn't started loading are judged ahead of the user's scrolling.
    document.querySelectorAll(CARDS).forEach(function (card) {
      if (badCards.has(card) || card.parentElement.closest(CARDS)) return;
      if (isGone(card)) { badCards.add(card); return; }
      var picture = linkedThumbnail(card);
      if (!picture) return;
      if (!scores.has(picture.key)) { picture.element = card; wanted.push(picture); }
      else if (isBad(scores.get(picture.key), card.textContent)) badCards.add(card);
    });
    document.querySelectorAll('[data-safina-bad]').forEach(function (card) {
      if (!badCards.has(card)) card.removeAttribute('data-safina-bad');
    });
    badCards.forEach(function (card) { card.setAttribute('data-safina-bad', ''); });
    var hold = judgeSearch(wanted);
    ok.forEach(function (img) {
      if (hold) { if (!thumbnailOf(img).icon) wait(img, true); return; }
      if (!img.hasAttribute('data-safina-ok')) img.setAttribute('data-safina-ok', '');
      wait(img, false);
    });
    // A preview that plays by itself in a list must not uncover a picture that is still being checked.
    document.documentElement.classList.toggle('safina-checking', !current() && [].some.call(document.querySelectorAll('.safina-wait'), function (box) {
      var r = box.getBoundingClientRect();
      return r.width && r.bottom > 0 && r.top < innerHeight;
    }));
    var playing = current();
    if (playing && !scores.has(playing.key)) wanted.push(playing);
    if (!search.refused) ask(wanted);
  }
  function wait(img, on) {
    var box = img.parentElement;
    if (!box || box.classList.contains('safina-wait') === on) return;
    if (on && getComputedStyle(box).position === 'static') box.style.position = 'relative';
    box.classList.toggle('safina-wait', on);
  }
  function current() {
    var id = location.pathname === '/watch' ? new URLSearchParams(location.search).get('v') : shortId(location.pathname);
    return id && thumbnail(id, location.pathname !== '/watch');
  }

  /** Why the open page must not be shown, or null. */
  function refusal() {
    var query = new URLSearchParams(location.search);
    if (pageChannels().some(function (key) { return gone.channels.has(key); })) return 'Nothing to show here';
    if (/^\/results|\/search$/.test(location.pathname)) {
      return search.refused && /^\/results/.test(location.pathname) ||
        explicit(query.get('search_query') || query.get('query'), true) ? 'No results found' : null;
    }
    var id = location.pathname === '/watch' ? query.get('v') : shortId(location.pathname);
    var video = id && (window.__safinaVideos || {})[id];
    var bad = explicit(document.title) || !!id && womenMusic(document.title), picture = current();
    if (id && gone.videos.has(id)) return 'This video is hidden';
    if (picture && scores.has(picture.key)) bad = bad || isBad(scores.get(picture.key), document.title);
    if (video) {
      var hashtags = (video.description.match(/#[^\s#]+/g) || []);
      var marks = video.tags.concat(hashtags).filter(function (tag) { return explicit(tag); });
      // One odd tag can be a mistake; two are not. Advice in the title clears the tags.
      bad = bad || video.unsafe || explicit(video.title) || womenMusic(video.title + ' ' + video.author) || marks.length > 1 && explicit(video.title + ' . ' + marks.join(' . '));
    }
    return bad ? 'This video is hidden' : null;
  }
  function guard() {
    var reason = refusal(), cover = document.getElementById('safina-cover');
    var judging = !reason && search.address !== null && !search.decided && !search.refused;
    document.documentElement.classList.toggle('safina-covered', !!reason || judging);
    if (!reason && !judging) return;
    if (!cover && document.body) {
      cover = document.createElement('div');
      cover.id = 'safina-cover';
      document.body.appendChild(cover);
    }
    if (cover && cover.dataset.says !== (reason || 'judging')) {
      cover.dataset.says = reason || 'judging';
      cover.textContent = '';
      if (judging) cover.appendChild(make('div', 'spinner'));
      cover.appendChild(document.createTextNode(reason || 'Checking the results…'));
    }
    if (judging) return;
    document.querySelectorAll('video').forEach(function (v) { v.muted = true; if (!v.paused) v.pause(); });
  }

  /* How many videos were left out of this search or feed; cards come and go while scrolling, so they are remembered. */
  var left = { address: null, keys: new Set() };
  function showCount() {
    var address = location.pathname + location.search, badge = document.getElementById('safina-count');
    if (left.address !== address) left = { address: address, keys: new Set() };
    var listed = /^\/(results|feed\/subscriptions)?$/.test(location.pathname);
    if (listed) document.querySelectorAll('[data-safina-bad], [data-safina-explicit]').forEach(function (card) {
      // Shelves that are never shown don't count.
      if (card.parentElement.closest(CARDS) || !card.parentElement.checkVisibility || !card.parentElement.checkVisibility()) return;
      var picture = linkedThumbnail(card);
      if (picture) left.keys.add(picture.key);
    });
    var text = listed && left.keys.size > 1 ? left.keys.size + ' filtered' : '';
    if (!badge) {
      if (!text || !document.body) return;
      badge = make('div');
      badge.id = 'safina-count';
      document.body.appendChild(badge);
    }
    if (badge.textContent !== text) badge.textContent = text;
    if (badge.hidden !== !text) badge.hidden = !text;
  }

  /* ---------------- "Report to Safina" in a video's three-dot menu ---------------- */

  var FLAG = 'M6 2a1 1 0 0 0-1 1v18a1 1 0 1 0 2 0v-6h11.4a1 1 0 0 0 .86-1.5L16.7 9l2.56-4.5A1 1 0 0 0 18.4 3H7a1 1 0 0 0-1-1zm1 3h9.7l-1.8 3.5a1 1 0 0 0 0 1L16.7 13H7z';
  var reporting = null;
  function cardLabel(card) {
    var named = card.querySelector('a[aria-label], a[title], [role="text"]');
    return named ? (named.getAttribute('aria-label') || named.getAttribute('title') || named.textContent).trim() : '';
  }
  function rememberVideo(target) {
    if (!target.closest('button') || target.closest('bottom-sheet-container')) return;
    var card = target.closest(CARDS), picture, page = pageChannels()[0] || null;
    while (card && card.parentElement.closest(CARDS)) card = card.parentElement.closest(CARDS);
    reporting = null;
    if (card) {
      var link = card.querySelector('a[href*="/@"], a[href*="/channel/"]'), title = card.querySelector('h3, h4');
      picture = linkedThumbnail(card);
      if (picture) reporting = {
        videoId: picture.id, short: picture.short, title: title ? title.textContent.trim() : cardLabel(card),
        channel: link ? channelKey(link.getAttribute('href')) : page, at: Date.now()
      };
    } else if (current() && !target.closest('.html5-video-player')) {
      picture = current();
      var video = (window.__safinaVideos || {})[picture.id] || {};
      reporting = { videoId: picture.id, short: picture.short, title: video.title || document.title, channel: page, channelName: video.author, at: Date.now() };
    }
  }
  function closeSheet(sheet) {
    var box = sheet.closest('bottom-sheet-container');
    var close = box && box.querySelector(':scope > .close-button, ytw-scrim');
    if (close) close.click();
  }
  function addReportRow() {
    if (!window.safinaThumbs || !reporting || Date.now() - reporting.at > 5000) return;
    var sheet = [].filter.call(document.querySelectorAll('.ytSpecBottomSheetLayoutBottomSheetContent'), function (s) { return s.offsetHeight > 20; })[0];
    if (!sheet || sheet.querySelector('#safina-report')) return;
    var about = reporting, svgNs = 'http://www.w3.org/2000/svg', row = document.createElement('button');
    row.id = 'safina-report';
    var svg = document.createElementNS(svgNs, 'svg'), path = document.createElementNS(svgNs, 'path');
    svg.setAttribute('viewBox', '0 0 24 24');
    path.setAttribute('d', FLAG);
    path.setAttribute('fill-rule', 'evenodd');
    svg.appendChild(path);
    row.appendChild(svg);
    row.appendChild(document.createTextNode('Report to Safina'));
    row.addEventListener('click', function (e) {
      e.stopPropagation();
      reporting = null;
      delete about.at;
      window.safinaThumbs.postMessage(JSON.stringify({ report: about }));
      gone.videos.add(about.videoId);
      closeSheet(sheet);
      schedule();
    });
    sheet.appendChild(row);
  }

  function scan() { loadGone(); hideExplicit(); checkThumbnails(); addReportRow(); checkThumbnails(); guard(); showCount(); }
  // New cards are handled before they are drawn; a busy page is then left alone for a moment.
  var queued = false, last = 0;
  function schedule() {
    if (queued) return;
    queued = true;
    var run = function () { queued = false; last = performance.now(); scan(); };
    if (performance.now() - last > 90) requestAnimationFrame(run); else setTimeout(run, 90);
  }
  new MutationObserver(function (changes) {
    changes.forEach(function (change) {
      // A reused picture element shows another video: blur it again at once.
      if (change.type === 'attributes') change.target.removeAttribute('data-safina-ok');
    });
    schedule();
  }).observe(document.documentElement, { childList: true, characterData: true, subtree: true, attributes: true, attributeFilter: ['src'] });

  /* ---------------- taps ---------------- */

  document.addEventListener('click', function (e) {
    setTimeout(addIcons, 60);
    var target = e.target && e.target.closest ? e.target : null;
    if (!target) return;
    rememberVideo(target);
    function stop() { e.preventDefault(); e.stopImmediatePropagation(); }
    if (target.closest('#safina-gear')) { stop(); location.href = 'safina://media'; return; }
    var goTo = target.closest('#safina-home') ? '/'
      : target.closest('#safina-library') ? '/feed/library'
      : target.closest('#safina-subs, ytm-home-logo, #home-icon, .mobile-topbar-logo') ? '/feed/subscriptions' : null;
    if (goTo) {
      stop();
      var here = location.pathname === '/feed/you' ? '/feed/library' : location.pathname;
      if (here === goTo) window.scrollTo(0, 0);
      else goInPage(goTo);
      return;
    }
    // YouTube would open its own description, which also recommends videos.
    if (target.closest('ytm-watch yt-video-metadata-view-model')) { stop(); openAbout('description'); return; }
    var a = target.closest('a[href]');
    if (!a) return;
    var u;
    try { u = new URL(a.href, location.href); } catch (err) { return; }
    if (!/(^|\.)youtube\.com$/.test(u.hostname)) return;
    var id = shortId(u.pathname);
    if (id) {
      stop();
      if (rules().shorts && isOwnList(location.pathname)) { saveList(); location.href = '/shorts/' + id; }
    } else if ((u.pathname === '/' && !rules().home) || (u.pathname === '/results' && !rules().search) ||
      /^\/(feed\/(home|explore|trending)|shorts\/?$)/.test(u.pathname)) {
      stop();
    }
  }, true);

  /* ---------------- video ads that got past start.js: silenced and jumped to their end ---------------- */

  var inAd = false, wasMuted = false, speed = 1;
  function skipAd() {
    var player = document.querySelector('.html5-video-player');
    var video = player && player.querySelector('video');
    if (!video) return;
    if (player.classList.contains('ad-showing') || player.classList.contains('ad-interrupting')) {
      if (!inAd) { inAd = true; wasMuted = video.muted; speed = video.playbackRate; }
      video.muted = true;
      var skip = player.querySelector('.ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button');
      if (skip) skip.click();
      // Jumping to the very end leaves the player waiting for several seconds; just short of it doesn't.
      video.playbackRate = 16;
      if (isFinite(video.duration) && video.currentTime < video.duration - 0.5) video.currentTime = video.duration - 0.3;
      if (video.paused) video.play();
    } else if (inAd) {
      inAd = false;
      video.muted = wasMuted;
      video.playbackRate = speed;
    }
  }
  setInterval(skipAd, 150);

  window.__safinaSync = function () {
    var path = location.pathname, id = shortId(path), root = document.documentElement.classList;
    root.toggle('safina-no-search', !rules().search);
    root.toggle('safina-no-posts', !rules().posts);
    root.toggle('safina-no-library', !rules().library);
    root.toggle('safina-no-home', !rules().home);
    root.toggle('safina-own', !!rules().shorts && isOwnList(path));
    root.toggle('safina-short', !!id);
    if (!id) locked = null;
    else if (!locked) locked = id;
    else if (locked !== id) location.replace('/shorts/' + locked);
    addIcons();
    addAbout();
    schedule();
    // The app keeps Restricted Mode on, so YouTube's switch for it would only mislead.
    if (path.indexOf('/select_site') === 0) {
      document.querySelectorAll('ytm-setting-boolean-renderer').forEach(function (row) {
        if (/restricted mode/i.test(row.textContent)) row.style.display = 'none';
      });
    }
  };
  window.__safinaSync();
  setInterval(window.__safinaSync, 500);
})();
