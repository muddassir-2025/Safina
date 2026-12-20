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
    // Spanish, Portuguese, French, German, Italian, Turkish, Indonesian, Malay, Vietnamese, Russian
    ['sexe|seks|sesso|секс', ADVICE + '|haramd[ıi]r|g[üu]nah|dosa|ислам\\S*|харам\\S*|грех\\S*|хадис\\S*|éducation|educaci[oó]n|educa[cç][aã]o'],
    ['desnud[ao]s|mujer desnuda|chicas? desnudas?|tetas|culona|peladas?( gostosa)?s?|gostosas?|mulher(es)? nuas?|femmes? nues?|filles? nues?|nackte (frau|frauen|m[äa]dchen)|donn[ae] nud[ae]|ragazz[ae] nud[ae]|' +
      'seksi|[çc][ıi]plak|bokep|telanjang|bugil|kh[ỏo]a th[âa]n|порно\\S*|голы[ех]|голая|эротик\\S*|эротическ\\S*|сексуальн\\S*|stringtanga|maillot de bain (try|haul|essayage)'],
    ['سكس\\w*|سکس|اباحي\\w*|إباحي\\w*|فحش فلم', ADVICE],
    ['عارية|عاريات|عري|لانجري|ملابس داخلية|بيكيني|مثيرة جنسيا|ننگی|ننگا|برہنہ'],
    ['सेक्स|पोर्न|अश्लील', 'लत|हराम|गुनाह|इस्लाम|छोड़\\S*'],
    ['सेक्सी|नंगी|नंगा|चुदाई|ब्रा पैंटी|हॉट (भाभी|लड़की|सीन|वीडियो)']
  ];
  // Scripts written without spaces: these are found inside longer words as well.
  var EXPLICIT_ANYWHERE = /야동|섹시|노출 ?(패션|의상|방송)|비키니|란제리|エロい|エロ動画|巨乳|グラビア|セクシー|水着(美女|ギャル|グラビア)|裸体|比基尼|色情|情色|性感(美女|内衣|热舞|熱舞)|หนังโป๊|เซ็กซี่/;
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

  /* Dance, and songs that point to women, are left out even when the thumbnail is harmless. */
  var DANCE = whole('dances?|dancing|dancers?|choreograph\\w*|mujra|garba|dandiya|ballet|ballerinas?|zumba|kathak|bharat(a)?nat(h)?yam|k[ -]?pop|girl ?groups?|blackpink|itzy|aespa|newjeans|le sserafim|item (songs?|numbers?|girls?)|' +
    'cheerleaders?|cheerleading|reggaeton|reguet[oó]n|perreo|bachata|kizomba|tango|' +
    'bailes?|bailando|bailar|bailarinas?|coreograf[ií]as?|danzas?|dan[cç]a|dan[cç]as|dan[cç]ando|dan[cç]arinas?|funk carioca|' +
    'danses?|danser|danseuses?|chor[ée]graphies?|tanz|tanzen|tanzt|t[äa]nzerin(nen)?|balli|ballo|ballare|balletto|ballerine|' +
    'dans[ıi]|dans[öo]z|oryantal|jogette?|goyang(an)?|tarian|menari|dangdut|khi[êe]u v[ũu]|v[ũu] đạo|' +
    'тан(ец|цы|ца|цев|цует|цуют|цевать)|танцовщиц\\S*|хореограф\\S*|নাচ|ড্যান্স|নৃত্য|நடனம்|டான்ஸ்|డాన్స్|' +
    'डांस|डान्स|नृत्य|नाच|ठुमके?|ڈانس|رقص\\S*|الرقص|راقصة');
  // Said about men, animals or games; a word for women in the same title outweighs it.
  var DANCE_OK = whole('last dance|men|mens|man|boys?|male|guys?|bees?|birds?|lions?|dragons?|robots?|peacocks?|spiders?|whirling|dabke|haka|football|goals?|fortnite|minecraft|roblox|sword|hombres?|chicos|homens|hommes|gar[cç]ons|m[äa]nner|jungs|uomini|ragazzi|erkek(ler)?|pria|мужчин\\S*|парн\\S*|رجال|شباب');
  var SONG = whole('songs?|music|musical|official (video|audio)|video song|lyrics?|lyrical|lyric video|m ?v|remix|mashup|concert|live performance|singers?|singing|jukebox|albums?|gaa?na|gane|gaane|geet|hits|hook ?steps?|sangeet|' +
    't ?series|zee music\\w*|sony ?music\\w*|tips official|speed records|saregama\\w*|desi music factory|white hill|aditya music|\\w*vevo|' +
    'afrobeats?|amapiano|[jc][ -]?pop|pop (hits|charts?)|eurovision|billboard|karaoke|baladas?|ballads?|playlist|' +
    'canci[oó]n(es)?|m[úu]sicas?|v[ií]deo ?clipe?|clipe|v[ií]deo oficial|letra|chansons?|musique|clip officiel|musik(video)?|schlager|canzon[ei]|musica|video ufficiale|' +
    'песн\\S*|музык\\S*|клип\\S*|[şs]ark[ıi](s[ıi]|lar[ıi]?)?|m[üu]zik|klip|lagu|lirik|nyanyi|nh[ạa]c|b[àa]i h[áa]t|গান|பாடல்\\S*|పాట\\S*|آهنگ|موزیک|ترانه|' +
    'गाना|गाने|गीत|सॉन्ग|संगीत|گانا|گانے|گیت|نغمہ|[أا]غني[ةه]|[أا]غاني|موسيقى|كليب');
  // Film, love and party songs nearly always show women, so their names count as well.
  var WOMEN = whole('bollywood|tollywood|kollywood|bhojpuri|haryanvi|romantic|romance|(love|party|hindi|punjabi|tamil|telugu|film|movie|wedding|sangeet) (songs?|music|hits|gaa?na|gane|gaane|geet|mashup|jukebox)|hook ?steps?|sangeet performances?|बॉलीवुड|रोमांटिक|(हिंदी|लव) (सॉन्ग|गाना|गाने|गीत)|' +
    'girls?|girlfriends?|women|woman|females?|lady|ladies|actress(es)?|heroines?|queens?|divas?|brides?|bridal|dulhan\\w*|bhabhi|aunt(y|ies|i)|wife|biwi|saali|bahu|' +
    'chicas?|mujer(es)?|novias?|se[ñn]oritas?|reinas?|mulher(es)?|meninas?|garotas?|noivas?|filles?|femmes?|meufs?|mari[ée]e|m[äa]dchen|frau(en)?|braut|ragazz[ae]|donn[ae]|sposa|' +
    'девушк\\S*|девочк\\S*|девчон\\S*|женщин\\S*|невест\\S*|красотк\\S*|k[ıi]z(lar)?|kad[ıi]n(lar)?|gelin|gadis|cewek|wanita|perempuan|ph[ụu] n[ữu]|c[ôo] g[áa]i|g[áa]i|' +
    'মেয়ে\\S*|பெண்\\S*|دختر\\S*|زن|زنان|canciones de amor|chansons? d amour|rom[âa]ntic[ao]s?|rom[âa]ntik|romantiques?|' +
    'ladki\\w*|kudi|kudiyan|gori|haseena|saree|sari|lehenga|ghagra|chunari|jhumka|payal|kajal|' +
    'लड़की|लड़कियां|भाभी|दुल्हन|साड़ी|गोरी|लहंगा|चुनरी|हसीना|لڑکی|لڑکیاں|دلہن|دلہنیا|حسینہ|بنات|بنت|فتاة|فتيات|نساء|امر[أا]ة|عروس|عروسة|' +
    'nora fatehi|katrina( kaif)?|deepika( padukone)?|alia bhatt|kareena|kriti sanon|kiara advani|janhvi( kapoor)?|sara ali khan|shraddha kapoor|disha patani|jacqueline|tamann?aah?( bhatia)?|' +
    'rashmika( mandanna)?|samantha|pooja hegde|urvashi rautela|malaika|madhuri( dixit)?|sapna choudhary|neha kakkar|shreya ghoshal|sunidhi chauhan|dhvani bhanushali|' +
    'blackpink|itzy|aespa|newjeans|le sserafim|taylor swift|ariana grande|dua lipa|beyonc[eé]|rihanna|shakira|selena gomez|billie eilish|katy perry|nicki minaj|cardi b|doja cat|sabrina carpenter|' +
    'karol g|anitta|rosal[ií]a|becky g|shenseea|tyla|ayra starr|aya nakamura|ava max|rita ora|charli xcx|chappell roan|madison beer|megan thee stallion|sza|hadise|aleyna tilki|inna|googoosh|' +
    'via vallen|nella kharisma|ayu ting ting|babymonster|' +
    'lady gaga|miley cyrus|olivia rodrigo|adele|jennifer lopez|nancy ajram|elissa|haifa wehbe|نانسي عجرم|اليسا|هيفاء');
  var MUSIC_OK = whole(ADVICE + '|nas(h)?eeds?|anas(h)?eeds?|naats?|hamd|nursery|rhymes?|alphabet|abc|kids|children|lullab(y|ies)|bhajans?|no music|without music|sholawat|shalawat|salawat|nasyid|qasidah?|ilahi(ler)?|нашид\\S*|enfants?|comptines?|ni[ñn]os|infantil(es)?|crian[cç]as|anak|[çc]ocuk\\S*|kinder\\S*|bambini|детск\\S*|детей|g[üu]nah|haramd[ıi]r|vocals? only|نشيد|[أا]ناشيد|نعت|حمد');

  // Korean, Japanese, Chinese and Thai
  var DANCE_ANYWHERE = /댄스|춤추|춤을|안무|직캠|걸그룹|ダンス|踊って|踊り子|舞蹈|跳舞|热舞|熱舞|广场舞|廣場舞|女团|女團|เต้น/;
  var SONG_ANYWHERE = /노래|뮤직비디오|음악|커버곡|가수|歌ってみた|音楽|主題歌|歌手|歌曲|情歌|音乐|音樂|เพลง/;
  var WOMEN_ANYWHERE = /여자|여성|여신|소녀|女の子|女子|女性|美女|女孩|女生|小姐姐|美少女|女歌手|情歌|ผู้หญิง|สาว/;
  var KIDS_ANYWHERE = /동요|어린이|童謡|こども|子供|儿歌|兒歌|儿童|兒童|เด็ก/;

  /** For video titles only, not for searches or comments. */
  window.__safinaWomenMusic = function (text) {
    var t = plain(text);
    if (!t || MUSIC_OK.test(t)) return false;
    var women = WOMEN.test(t) || WOMEN_ANYWHERE.test(t);
    if (DANCE_ANYWHERE.test(t) || women && SONG_ANYWHERE.test(t)) return !KIDS_ANYWHERE.test(t);
    return DANCE.test(t) && (women || !DANCE_OK.test(t)) || women && SONG.test(t);
  };
  window.__safinaSuspicious = function (text) { return SUSPICIOUS.test(plain(text)); };
  window.__safinaExplicit = function (text, isSearch) {
    var t = plain(text);
    if (!t) return false;
    return EXPLICIT_ANYWHERE.test(t) || compiled.some(function (rule) { return rule[0].test(t) && !(rule[1] && rule[1].test(t)); }) ||
      (!!isSearch && SEARCH_ONLY.test(t) && !SEARCH_OK.test(t));
  };
})();
