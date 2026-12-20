/* Decides whether a title, search or tag is explicit. Works on whole words and phrases, so
   "Essex", "BRA vs ARG" or "naked eye" pass. Each rule: [words, words that make it harmless]. */
(function () {
  if (window.__safinaExplicit) return;

  // Lessons and advice about these topics stay reachable.
  var ADVICE = 'addict\\w*|quit\\w*|stop(ping)?|overcom\\w*|avoid\\w*|recover\\w*|rehab|harms?|harmful|dangers?|effects?|haram|halal|' +
    'islam\\w*|muslims?|quran|hadith|sins?|sinful|rulings?|fatwa|fiqh|repent\\w*|tawbah?|zina|mufti|sheikh|shaykh|maulana|lower\\w* (your |the )?gaze|' +
    'حكم|ادمان|إدمان|ترك|علاج|التخلص|حرام|الاسلام|الإسلام|توبة|التوبة|گناہ|توبہ|ہارام';

  var RULES = [
    ['porn\\w*|prons?|masturbat\\w*|only ?fans|nudity|nudism|sex addiction', ADVICE],
    ['sex', ADVICE + '|educat\\w*|ed|same|opposite|traffick\\w*|offenders?|crimes?|determination|linked|chromosomes?|ratio|hormones?|biology|gender|health|reassignment'],
    ['sex (scenes?|tapes?|videos?|positions?|stor(y|ies)|toys?|dolls?|appeal|kitten)|(hot|hard|rough|live|phone|anal|oral|lesbian) sex|sexting|sexual (positions?|pleasures?|fantas\\w+)'],
    ['sexy\\w*|sexiest|sexier|sexo|sexi|saxy|sxy|xxx|xnxx|xvideos?|xhamster|redtube|youporn|brazzers|hentai|ecchi|nsfw|fansly|milfs?|gilfs?|camgirls?|cam girls?|erotic\\w*|erotica|fetish\\w*|kinky|kama ?sutra|orgasm\\w*|blow ?jobs?|hand ?jobs?|gang ?bang|threesome|incest|bdsm|bondage|soft ?core|horny|dildos?|vibrators?|boobs?|titties|tiddies|big tits|boobies|booty|bubble butt|pawg|thicc|big (ass|butt|breasts?)|nipples?|camel ?toe|up ?skirt|down ?blouse|side ?boob|under ?boob|topless|bottomless girl|braless|no bra|pant(y|ies)|thongs?|g ?strings?|stripteases?|strip (tease|club|show|poker|dance)s?|lap ?dances?|pole ?danc\\w+|twerk\\w*|playboy|call girls?|escort (girls?|service)|sugar bab(y|ies)'],
    ['nudes?|nudist\\w*|nude(model|girl|art|women)s?', 'lipsticks?|lip|makeup|nails?|heels?|eyeshadow|palette|shades?|colou?rs?|foundation'],
    ['nak(ed|id)', 'eyes?|mole|rats?|cakes?|juice|gun|truth|singularit\\w+|scientists?|bikes?(?! ride)|wires?|shorts? ?selling|calls?|puts?|options?|domain'],
    ['lingerie\\w*|negligee|nightie haul|under ?wear (haul|model|try|show|review|ad)s?|bra(s|lette|lettes)?( and| &)? (pant\\w+|try|haul|fitting|size|review|sets?|shopping|removal|less|challenge|change|strap)|(sports|push ?up|lace|see through|transparent|wearing|without|remove|my|her|in|hot) bras?'],
    ['(micro |string |mini |hot |girl )?bikinis?\\w*|swim ?(suit|wear)s?|monokini|bathing suits?', 'bottom|atoll|burkini|modest|hijab\\w*|mens?|diy|spongebob|ski|program|reaction to|olympic\\w*|racing|arena|speedo'],
    ['try[- ]?ons?( \\w+){0,3} haul|tryonhaul\\w*|haul( \\w+){0,3} try[- ]?ons?|try[- ]?on (dress|skirt|leggings?|top|clothes|outfits?|clothing)\\w*', 'hijab\\w*|abaya\\w*|jilbab\\w*|modest\\w*|niqab\\w*|thob?e?s?|shoes?|sneakers?|watch(es)?|glasses|mens?|boys|kids|baby|kurta|jubba\\w*'],
    ['(see ?(through|thru)|transparent|sheer|mesh) (dress|top|clothes|clothing|outfit|haul|shirt|skirt|leggings?|try|saree|blouse)\\w*|wardrobe malfunctions?|oops moments?|cleavages?|(yoga pants|leggings?|mini ?skirt|short dress) (try|haul|challenge)'],
    ['hot (girls?|women|woman|babes?|chicks?|aunt(y|ies|i)|bhabhi|desi|danc\\w+|scenes?|romance|romantic|kiss\\w*|body|actress\\w*|yoga|maal|navel|saree|item)|hotgirls?|(desi|indian|sexy) bhabhi|(kiss(ing)?|bed ?room|bed|romantic|intimate|bathroom|shower) scenes?|making out|make ?out (session|scene)s?|navel (show|kiss|scene)s?|bath(ing)? (video )?girls?|girls? (bathing|undress\\w*|strip\\w*)|undress\\w*|seduc(e|es|ing|tive|tress)|semi ?nude|adult (video|film|movie|star|content|web ?series)s?|(18|21) ?\\+ (only|video|movie|web ?series|content|scenes?)s?|uncut web ?series|b ?grade movies?|ullu (web ?series|original|hot)\\w*'],
    ['body ?con\\w*|backless|swim ?week|miami swim', 'chair|stool|bench|booster|hijab|modest'],
    ['bhojpuri( \\w+){0,2} (songs?|video|gana|gaana|dance|hit)|भोजपुरी( \\S+){0,2} (सॉन्ग|गाना|गाने|वीडियो|गीत)', 'bhajan|bhakti|comedy|news|chhath|भजन|भक्ति|छठ|निर्गुण'],
    ['ch[uo]dai|chudi|nang[iae]|nangi ladki|randi|desi mms|viral mms|mms (video|leak\\w*)|leaked (video|mms|photos?)'],
    ['سكس\\w*|سکس|اباحي\\w*|إباحي\\w*|فحش فلم', ADVICE],
    ['عارية|عاريات|عري|لانجري|ملابس داخلية|بيكيني|مثيرة جنسيا|ننگی|ننگا|برہنہ'],
    ['सेक्स|पोर्न|अश्लील', 'लत|हराम|गुनाह|इस्लाम|छोड़\\S*'],
    ['सेक्सी|नंगी|नंगा|चुदाई|ब्रा पैंटी|हॉट (भाभी|लड़की|सीन|वीडियो)']
  ];
  function whole(words) {
    return new RegExp('(?<![\\p{L}\\p{M}\\p{N}])(?:' + words + ')(?![\\p{L}\\p{M}\\p{N}])', 'u');
  }
  var compiled = RULES.map(function (rule) { return [whole(rule[0]), rule[1] && whole(rule[1])]; });
  // Alone these say nothing in a title, but nobody searches them for anything else here.
  var SEARCH_ONLY = whole('bras?|underwear|inner ?wear|breasts?|butts?|ass|hot video|hot song|girls? hot|kissing|desi girls?|sensual|try[- ]?on|18 ?\\+');
  var SEARCH_OK = whole('vs|v|brazil|argentina|cancer|feeding|milk|pump|chicken|exercise|workout|prophet|glasses|mens?|hijab|abaya|' + ADVICE);

  // Fine alone; with a borderline picture they decide against it.
  var SUSPICIOUS = whole('mini ?dress(es)?|mini ?skirts?|short (dress|skirt)(es|s)?|yoga pants|leggings?|squats?|glutes?|booty|blouses?( designs?)?|back neck|neck designs?|' +
    'runway|fashion (show|week)|beach|pool( party)?|night out|night ?wear|night ?suits?|night(y|ies)|pajamas?|romantic|romance|official (music )?video|item songs?|hot|navel|' +
    'saree (draping|lover|look)s?|crop tops?|outfits?|try[- ]?on|haul|body ?suits?|shape ?wear|corsets?|tight|dance|girls?|model(s|ing)?|fancam|cosplay|festival|photo ?shoot|gym girl|workout');

  var LOOKALIKES = { '0': 'o', '1': 'i', '3': 'e', '4': 'a', '5': 's', '@': 'a', '$': 's' };
  function plain(text) {
    return String(text || '').normalize('NFKC').toLowerCase()
      .replace(/[\u200b-\u200f\u2060\ufeff\u064b-\u0652\u0640]/g, '')
      .replace(/[_#|/\\.,:;!?()[\]{}"“”'’*~^=<>]+/g, ' ')
      // s3xy, p0rn
      .replace(/[a-z0-9@$]*[a-z][a-z0-9@$]*/g, function (word) {
        return /[013-5@$]/.test(word) && !/^\d/.test(word) ? word.replace(/[01345@$]/g, function (c) { return LOOKALIKES[c]; }) : word;
      })
      // n u d e, s-e-x-y
      .replace(/(^|\s)((?:[a-z][\s-]){2,}[a-z])(?=\s|$)/g, function (all, before, letters) { return before + letters.replace(/[\s-]/g, ''); })
      // sexyyy
      .replace(/([a-wyz])\1{2,}/g, '$1')
      .replace(/\s+/g, ' ').trim();
  }

  window.__safinaSuspicious = function (text) { return SUSPICIOUS.test(plain(text)); };
  window.__safinaExplicit = function (text, isSearch) {
    var t = plain(text);
    if (!t) return false;
    return compiled.some(function (rule) { return rule[0].test(t) && !(rule[1] && rule[1].test(t)); }) ||
      (!!isSearch && SEARCH_ONLY.test(t) && !SEARCH_OK.test(t));
  };
})();
