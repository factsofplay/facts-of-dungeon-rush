# Texts of Facts of Dungeon Rush, part 1. Order: en, tr, ar, fr, de, it, ja, ko, es, pt.
# Game words (Pick One, Choose, Enchantment, Mastery, stat names) stay English in every language.
S = {}
def k(key, *v):
    assert len(v) == 10, key
    assert key not in S, key
    S[key] = list(v)

# ---- tabs, header ----
k("tab.game", "GAME", "OYUN", "اللعبة", "JEU", "SPIEL", "GIOCO", "ゲーム", "게임", "JUEGO", "JOGO")
k("tab.hero", "HERO", "KARAKTER", "البطل", "HÉROS", "HELD", "EROE", "キャラ", "캐릭터", "HÉROE", "HERÓI")
k("tab.gear", "GEAR", "EKİPMAN", "العتاد", "ÉQUIPEMENT", "AUSRÜSTUNG", "EQUIPAGGIAMENTO", "装備", "장비", "EQUIPO", "EQUIPAMENTO")
k("tab.log", "LOG", "GÜNLÜK", "السجل", "JOURNAL", "PROTOKOLL", "REGISTRO", "ログ", "기록", "REGISTRO", "REGISTRO")
k("head.running", "RUNNING", "ÇALIŞIYOR", "يعمل", "ACTIF", "LÄUFT", "ATTIVO", "実行中", "실행 중", "ACTIVO", "ATIVO")
k("head.stopped", "STOPPED", "DURDU", "متوقف", "ARRÊTÉ", "GESTOPPT", "FERMO", "停止中", "중지됨", "DETENIDO", "PARADO")

# ---- status panel ----
k("status.hint",
  "Press START and choose the game in the screen sharing dialog.",
  "BAŞLAT'a bas, ekran paylaşımında oyunu seç.",
  "اضغط «ابدأ» واختر اللعبة في نافذة مشاركة الشاشة.",
  "Appuie sur DÉMARRER et choisis le jeu dans la fenêtre de partage d'écran.",
  "Tippe auf START und wähle im Dialog zur Bildschirmfreigabe das Spiel.",
  "Premi AVVIA e scegli il gioco nella finestra di condivisione dello schermo.",
  "「開始」を押し、画面共有のダイアログでゲームを選んでください。",
  "시작을 누르고 화면 공유 창에서 게임을 선택하세요.",
  "Pulsa INICIAR y elige el juego en el diálogo para compartir pantalla.",
  "Toque em INICIAR e escolha o jogo na janela de compartilhamento de tela.")
k("btn.start", "START", "BAŞLAT", "ابدأ", "DÉMARRER", "START", "AVVIA", "開始", "시작", "INICIAR", "INICIAR")
k("btn.stop", "STOP", "DURDUR", "إيقاف", "ARRÊTER", "STOPP", "FERMA", "停止", "중지", "DETENER", "PARAR")
k("perm.overlay.btn",
  "ALLOW DISPLAY OVER OTHER APPS", "ÜSTTE GÖSTERME İZNİ VER", "اسمح بالظهور فوق التطبيقات الأخرى",
  "AUTORISER L'AFFICHAGE PAR-DESSUS", "EINBLENDEN ÜBER APPS ERLAUBEN", "CONSENTI LA SOVRAPPOSIZIONE",
  "他のアプリの上に表示を許可", "다른 앱 위에 표시 허용", "PERMITIR MOSTRAR SOBRE OTRAS APPS", "PERMITIR SOBREPOR OUTROS APPS")
k("perm.usage.btn",
  "HIDE OUTSIDE THE GAME: ALLOW", "OYUN DIŞINDA GİZLE: İZİN VER", "الإخفاء خارج اللعبة: اسمح",
  "MASQUER HORS DU JEU : AUTORISER", "AUSSERHALB DES SPIELS AUSBLENDEN", "NASCONDI FUORI DAL GIOCO: CONSENTI",
  "ゲーム外では隠す：許可", "게임 밖에서 숨기기: 허용", "OCULTAR FUERA DEL JUEGO: PERMITIR", "OCULTAR FORA DO JOGO: PERMITIR")
k("perm.usage.info",
  "Turn on Facts of Dungeon Rush in the usage access list. Without it the advice box may stay on screen after you leave the game.",
  "Kullanım erişimi listesinde Facts of Dungeon Rush'ı aç. Bu izin olmadan öneri kutusu oyundan çıkınca da ekranda kalabilir.",
  "فعّل Facts of Dungeon Rush في قائمة الوصول إلى بيانات الاستخدام. بدون هذا الإذن قد يبقى مربع النصيحة على الشاشة بعد خروجك من اللعبة.",
  "Active Facts of Dungeon Rush dans la liste d'accès aux données d'utilisation. Sans cela, l'encart de conseil peut rester à l'écran après avoir quitté le jeu.",
  "Aktiviere Facts of Dungeon Rush in der Liste für den Zugriff auf Nutzungsdaten. Ohne diese Berechtigung kann der Hinweis nach dem Verlassen des Spiels sichtbar bleiben.",
  "Attiva Facts of Dungeon Rush nell'elenco dell'accesso ai dati di utilizzo. Senza questo permesso il riquadro dei consigli può restare sullo schermo anche fuori dal gioco.",
  "「使用状況へのアクセス」の一覧でFacts of Dungeon Rushをオンにしてください。オフのままだと、ゲームを離れても助言の枠が画面に残ることがあります。",
  "사용 정보 접근 목록에서 Facts of Dungeon Rush을 켜세요. 이 권한이 없으면 게임을 나간 뒤에도 조언 상자가 화면에 남을 수 있습니다.",
  "Activa Facts of Dungeon Rush en la lista de acceso a datos de uso. Sin este permiso, el cuadro de consejo puede seguir en pantalla al salir del juego.",
  "Ative o Facts of Dungeon Rush na lista de acesso a dados de uso. Sem essa permissão, a caixa de dica pode continuar na tela depois que você sair do jogo.")
k("auto.on", "AUTO-PICK: ON", "OTO SEÇ: AÇIK", "الاختيار التلقائي: مفعّل", "CHOIX AUTO : ACTIVÉ", "AUTO-WAHL: AN",
  "SCELTA AUTO: ATTIVA", "自動選択：オン", "자동 선택: 켜짐", "ELECCIÓN AUTO: SÍ", "ESCOLHA AUTO: LIGADA")
k("auto.off", "AUTO-PICK: OFF", "OTO SEÇ: KAPALI", "الاختيار التلقائي: متوقف", "CHOIX AUTO : DÉSACTIVÉ", "AUTO-WAHL: AUS",
  "SCELTA AUTO: DISATTIVA", "自動選択：オフ", "자동 선택: 꺼짐", "ELECCIÓN AUTO: NO", "ESCOLHA AUTO: DESLIGADA")
k("perm.acc.btn", "ALLOW ACCESSIBILITY", "ERİŞİLEBİLİRLİK İZNİ VER", "اسمح بإذن تسهيل الاستخدام", "AUTORISER L'ACCESSIBILITÉ",
  "BEDIENUNGSHILFE ERLAUBEN", "CONSENTI L'ACCESSIBILITÀ", "ユーザー補助を許可", "접근성 권한 허용", "PERMITIR ACCESIBILIDAD", "PERMITIR ACESSIBILIDADE")
k("perm.acc.info",
  "In the accessibility settings, among the installed apps, turn on \"Facts of Dungeon Rush\". If Android says the setting is restricted: App info → ⋮ → Allow restricted settings.",
  "Erişilebilirlik ayarlarında yüklü uygulamalar arasından \"Facts of Dungeon Rush\"ı aç. Kısıtlı ayar uyarısı çıkarsa: Uygulama bilgisi → ⋮ → Kısıtlı ayarlara izin ver.",
  "في إعدادات تسهيل الاستخدام، ضمن التطبيقات المثبتة، فعّل «Facts of Dungeon Rush». إذا قال Android إن الإعداد مقيّد: معلومات التطبيق ← ⋮ ← السماح بالإعدادات المقيّدة.",
  "Dans les réglages d'accessibilité, parmi les applis installées, active « Facts of Dungeon Rush ». Si Android indique un paramètre restreint : Infos sur l'appli → ⋮ → Autoriser les paramètres restreints.",
  "Aktiviere in den Bedienungshilfen unter den installierten Apps „Facts of Dungeon Rush“. Meldet Android eine eingeschränkte Einstellung: App-Info → ⋮ → Eingeschränkte Einstellungen zulassen.",
  "Nelle impostazioni di accessibilità, tra le app installate, attiva \"Facts of Dungeon Rush\". Se Android dice che l'impostazione è limitata: Info app → ⋮ → Consenti impostazioni con limitazioni.",
  "ユーザー補助の設定で、インストール済みアプリの中から「Facts of Dungeon Rush」をオンにしてください。制限付き設定と表示されたら：アプリ情報 → ⋮ → 制限付き設定を許可。",
  "접근성 설정의 설치된 앱에서 'Facts of Dungeon Rush'을 켜세요. 제한된 설정이라는 안내가 나오면: 앱 정보 → ⋮ → 제한된 설정 허용.",
  "En los ajustes de accesibilidad, entre las apps instaladas, activa «Facts of Dungeon Rush». Si Android dice que el ajuste está restringido: Información de la app → ⋮ → Permitir ajustes restringidos.",
  "Nas configurações de acessibilidade, entre os apps instalados, ative \"Facts of Dungeon Rush\". Se o Android disser que a configuração é restrita: Informações do app → ⋮ → Permitir configurações restritas.")

# ---- focus ----
k("focus.title", "FOCUS", "ODAK", "التركيز", "ORIENTATION", "FOKUS", "FOCUS", "方針", "방향", "ENFOQUE", "FOCO")
k("focus.auto", "AUTO", "OTOMATİK", "تلقائي", "AUTO", "AUTO", "AUTO", "自動", "자동", "AUTO", "AUTO")
k("focus.melee.info",
  "Melee Damage counts, Ranged is wasted. On weapon screens a [Melee] weapon is always advised.",
  "Melee Damage sayılır, Ranged boşa gider. Silah ekranlarında [Melee] silah her zaman önerilir.",
  "يُحسب Melee Damage ويضيع Ranged. في شاشات السلاح يُنصح دائمًا بسلاح [Melee].",
  "Melee Damage compte, Ranged est perdu. Sur les écrans d'arme, une arme [Melee] est toujours conseillée.",
  "Melee Damage zählt, Ranged ist verschwendet. Bei Waffen wird immer eine [Melee]-Waffe empfohlen.",
  "Conta Melee Damage, Ranged va sprecato. Nelle schermate delle armi si consiglia sempre un'arma [Melee].",
  "Melee Damageが有効で、Rangedは無駄になります。武器の画面では常に[Melee]武器をすすめます。",
  "Melee Damage가 계산되고 Ranged는 낭비됩니다. 무기 화면에서는 항상 [Melee] 무기를 추천합니다.",
  "Cuenta Melee Damage, Ranged se desperdicia. En las pantallas de armas siempre se aconseja un arma [Melee].",
  "Melee Damage conta, Ranged é desperdiçado. Nas telas de arma, uma arma [Melee] é sempre recomendada.")
k("focus.ranged.info",
  "Ranged Damage counts, Melee is wasted. On weapon screens a [Ranged] weapon is always advised. While you switch, your power may drop for a while as melee items are left behind.",
  "Ranged Damage sayılır, Melee boşa gider. Silah ekranlarında [Ranged] silah her zaman önerilir. Geçiş sürecinde melee eşyalar bırakıldığı için gücün bir süre düşebilir.",
  "يُحسب Ranged Damage ويضيع Melee. في شاشات السلاح يُنصح دائمًا بسلاح [Ranged]. أثناء التحول قد تنخفض قوتك فترة لأنك تترك عتاد melee.",
  "Ranged Damage compte, Melee est perdu. Sur les écrans d'arme, une arme [Ranged] est toujours conseillée. Pendant la transition, ta puissance peut baisser un moment, le temps de quitter les objets melee.",
  "Ranged Damage zählt, Melee ist verschwendet. Bei Waffen wird immer eine [Ranged]-Waffe empfohlen. Während des Wechsels kann deine Stärke eine Weile sinken, weil Melee-Items wegfallen.",
  "Conta Ranged Damage, Melee va sprecato. Nelle schermate delle armi si consiglia sempre un'arma [Ranged]. Durante il passaggio la tua potenza può calare per un po', perché lasci gli oggetti melee.",
  "Ranged Damageが有効で、Meleeは無駄になります。武器の画面では常に[Ranged]武器をすすめます。切り替え中はmelee装備を手放すため、しばらく戦力が下がることがあります。",
  "Ranged Damage가 계산되고 Melee는 낭비됩니다. 무기 화면에서는 항상 [Ranged] 무기를 추천합니다. 전환하는 동안 melee 장비를 버리게 되어 한동안 전투력이 떨어질 수 있습니다.",
  "Cuenta Ranged Damage, Melee se desperdicia. En las pantallas de armas siempre se aconseja un arma [Ranged]. Durante el cambio tu poder puede bajar un tiempo, al ir dejando los objetos melee.",
  "Ranged Damage conta, Melee é desperdiçado. Nas telas de arma, uma arma [Ranged] é sempre recomendada. Durante a troca, seu poder pode cair por um tempo, enquanto os itens melee ficam para trás.")
k("focus.auto.info",
  "By the equipped weapon: a [Melee] weapon counts Melee Damage, a [Ranged] one Ranged Damage.",
  "Takılı silaha göre: silah [Melee] ise Melee, [Ranged] ise Ranged Damage sayılır.",
  "حسب السلاح المجهز: سلاح [Melee] يحسب Melee Damage، وسلاح [Ranged] يحسب Ranged Damage.",
  "Selon l'arme équipée : une arme [Melee] compte Melee Damage, une arme [Ranged] compte Ranged Damage.",
  "Nach der angelegten Waffe: Eine [Melee]-Waffe zählt Melee Damage, eine [Ranged]-Waffe Ranged Damage.",
  "In base all'arma equipaggiata: un'arma [Melee] conta Melee Damage, una [Ranged] conta Ranged Damage.",
  "装備中の武器で決まります：[Melee]武器ならMelee Damage、[Ranged]武器ならRanged Damageを計算します。",
  "장착한 무기에 따라: [Melee] 무기는 Melee Damage를, [Ranged] 무기는 Ranged Damage를 계산합니다.",
  "Según el arma equipada: un arma [Melee] cuenta Melee Damage, una [Ranged] cuenta Ranged Damage.",
  "Pela arma equipada: uma arma [Melee] conta Melee Damage, uma [Ranged] conta Ranged Damage.")
k("focus.weapon.ok", "Weapon: {0}", "Silah: {0}", "السلاح: {0}", "Arme : {0}", "Waffe: {0}", "Arma: {0}", "武器：{0}", "무기: {0}", "Arma: {0}", "Arma: {0}")
k("focus.weapon.unknown", "Weapon: {0} (type not read)", "Silah: {0} (türü okunamadı)", "السلاح: {0} (لم يُقرأ نوعه)",
  "Arme : {0} (type non lu)", "Waffe: {0} (Typ nicht gelesen)", "Arma: {0} (tipo non letto)", "武器：{0}（種類を読めず）",
  "무기: {0} (종류를 읽지 못함)", "Arma: {0} (tipo no leído)", "Arma: {0} (tipo não lido)")
k("focus.weapon.not", "Weapon: {0} · not {1} yet", "Silah: {0} · henüz {1} değil", "السلاح: {0} · ليس {1} بعد",
  "Arme : {0} · pas encore {1}", "Waffe: {0} · noch nicht {1}", "Arma: {0} · non ancora {1}", "武器：{0} · まだ{1}ではありません",
  "무기: {0} · 아직 {1} 아님", "Arma: {0} · aún no es {1}", "Arma: {0} · ainda não é {1}")
k("focus.wasted.none", "No wasted {0} stat left", "Boşa giden {0} statı kalmadı", "لم يبقَ أي {0} ضائع",
  "Plus aucune stat {0} perdue", "Kein verschwendeter {0}-Wert mehr", "Nessuna stat {0} sprecata", "無駄な{0}ステータスはもうありません",
  "낭비되는 {0} 스탯이 없습니다", "No queda ninguna stat {0} desperdiciada", "Nenhum atributo {0} desperdiçado")
k("focus.wasted", "Wasted: {0} {1} (on {2} items)", "Boşa giden: {0} {1} ({2} itemde)", "الضائع: {0} {1} (في {2} قطع)",
  "Perdu : {0} {1} (sur {2} objets)", "Verschwendet: {0} {1} (auf {2} Items)", "Sprecato: {0} {1} (su {2} oggetti)",
  "無駄：{0} {1}（{2}個の装備）", "낭비: {0} {1} (장비 {2}개)", "Desperdiciado: {0} {1} (en {2} objetos)", "Desperdiçado: {0} {1} (em {2} itens)")
k("focus.seen", "{0} weapons seen in Pick Ones: {1}", "Pick One'larda görülen {0} silah: {1}", "أسلحة {0} التي ظهرت في Pick One: {1}",
  "Armes {0} vues dans les Pick One : {1}", "{0}-Waffen in Pick Ones gesehen: {1}", "Armi {0} viste nei Pick One: {1}",
  "Pick Oneで見た{0}武器：{1}", "Pick One에서 본 {0} 무기: {1}", "Armas {0} vistas en Pick One: {1}", "Armas {0} vistas nos Pick One: {1}")

# ---- last Pick One ----
k("last.title", "LAST PICK ONE", "SON PICK ONE", "آخر Pick One", "DERNIER PICK ONE", "LETZTES PICK ONE", "ULTIMO PICK ONE",
  "前回のPick One", "최근 Pick One", "ÚLTIMO PICK ONE", "ÚLTIMO PICK ONE")
k("last.none",
  "Not read yet. It shows here when a Pick One screen opens in the game.",
  "Henüz okunmadı. Oyunda bir Pick One ekranı açıldığında burada görünür.",
  "لم يُقرأ بعد. يظهر هنا عندما تُفتح شاشة Pick One في اللعبة.",
  "Rien de lu pour l'instant. Ça s'affiche ici quand un écran Pick One s'ouvre dans le jeu.",
  "Noch nichts gelesen. Es erscheint hier, sobald im Spiel ein Pick One geöffnet wird.",
  "Non ancora letto. Compare qui quando nel gioco si apre una schermata Pick One.",
  "まだ読み取っていません。ゲームでPick One画面が開くとここに表示されます。",
  "아직 읽지 않았습니다. 게임에서 Pick One 화면이 열리면 여기에 표시됩니다.",
  "Aún no leído. Aparece aquí cuando se abre una pantalla Pick One en el juego.",
  "Ainda não lido. Aparece aqui quando uma tela Pick One abre no jogo.")
k("pick.none", "NO ADVICE", "ÖNERİ YOK", "لا نصيحة", "PAS DE CONSEIL", "KEIN RAT", "NESSUN CONSIGLIO", "助言なし", "조언 없음", "SIN CONSEJO", "SEM DICA")
k("pick.reading", "READING…", "OKUNUYOR…", "جارٍ القراءة…", "LECTURE…", "LESE…", "LETTURA…", "読み取り中…", "읽는 중…", "LEYENDO…", "LENDO…")
k("pick.take", "TAKE THE RIGHT ONE", "SAĞDAKİNİ AL", "خذ اليمنى", "PRENDS À DROITE", "RECHTS NEHMEN", "PRENDI DESTRA",
  "右を取る", "오른쪽 선택", "TOMA LA DERECHA", "PEGUE A DIREITA")
k("pick.keep", "KEEP CURRENT", "MEVCUDU TUT", "احتفظ بالحالية", "GARDE L'ACTUEL", "BEHALTEN", "TIENI L'ATTUALE",
  "今のを残す", "현재 유지", "QUÉDATE EL ACTUAL", "MANTENHA O ATUAL")
k("pick.tie", "TIE", "BERABERE", "تعادل", "ÉGALITÉ", "GLEICHSTAND", "PARI", "互角", "동점", "EMPATE", "EMPATE")
k("pick.current", "CURRENT", "MEVCUT", "الحالية", "ACTUEL", "AKTUELL", "ATTUALE", "現状", "현재", "ACTUAL", "ATUAL")
k("pick.focus", "FOCUS", "ODAK", "التركيز", "ORIENTATION", "FOKUS", "FOCUS", "方針", "방향", "ENFOQUE", "FOCO")
k("pick.pts", "{0} pts", "{0} puan", "{0} نقطة", "{0} pts", "{0} Pkt.", "{0} pt", "{0}pt", "{0}점", "{0} pts", "{0} pts")
k("pick.autoing", "AUTO-PICKING…", "OTO SEÇİLİYOR…", "جارٍ الاختيار التلقائي…", "CHOIX AUTO…", "AUTO-WAHL…", "SCELTA AUTO…",
  "自動選択中…", "자동 선택 중…", "ELIGIENDO…", "ESCOLHENDO…")
k("pick.msg.reading", "Advice comes once the cards are sharp", "Kartlar netleşince öneri gelecek", "تأتي النصيحة عندما تتضح البطاقات",
  "Le conseil arrive quand les cartes sont nettes", "Der Rat kommt, sobald die Karten scharf sind", "Il consiglio arriva quando le carte sono nitide",
  "カードがはっきりしたら助言します", "카드가 선명해지면 조언이 나옵니다", "El consejo llega cuando las cartas estén nítidas", "A dica vem quando as cartas ficarem nítidas")
k("pick.msg.noslot", "Slot not recognized", "Slot anlaşılamadı", "لم يُعرف موضع القطعة", "Emplacement non reconnu", "Slot nicht erkannt",
  "Slot non riconosciuto", "部位がわかりません", "부위를 알 수 없음", "Ranura no reconocida", "Slot não reconhecido")
k("pick.msg.suspect", "A line could not be read, no advice", "Bir satır okunamadı, öneri yok", "تعذرت قراءة سطر، لا نصيحة",
  "Une ligne illisible, pas de conseil", "Eine Zeile unlesbar, kein Rat", "Una riga illeggibile, nessun consiglio",
  "読めない行があり、助言なし", "읽지 못한 줄이 있어 조언 없음", "Una línea ilegible, sin consejo", "Uma linha ilegível, sem dica")
k("pick.msg.insane", "The reading looks wrong, no advice", "Okuma şüpheli, öneri yok", "القراءة مشكوك فيها، لا نصيحة",
  "Lecture douteuse, pas de conseil", "Lesung zweifelhaft, kein Rat", "Lettura dubbia, nessun consiglio",
  "読み取りが怪しいため助言なし", "읽기가 의심스러워 조언 없음", "Lectura dudosa, sin consejo", "Leitura duvidosa, sem dica")
k("last.suspect",
  "A line could not be read. Nothing was calculated, to avoid wrong advice.",
  "Bir satır okunamadı. Yanlış öneri vermemek için hesap yapılmadı.",
  "تعذرت قراءة سطر. لم يُجرَ أي حساب لتجنّب نصيحة خاطئة.",
  "Une ligne n'a pas pu être lue. Aucun calcul, pour éviter un mauvais conseil.",
  "Eine Zeile war unlesbar. Es wurde nichts berechnet, um keinen falschen Rat zu geben.",
  "Una riga non è stata letta. Nessun calcolo, per non dare un consiglio sbagliato.",
  "読めない行がありました。誤った助言を避けるため計算していません。",
  "읽지 못한 줄이 있습니다. 잘못된 조언을 피하려고 계산하지 않았습니다.",
  "No se pudo leer una línea. No se calculó nada, para no dar un consejo erróneo.",
  "Uma linha não foi lida. Nada foi calculado, para evitar uma dica errada.")
k("last.insane",
  "The result was unrealistic, maybe a reading error; it was ignored.",
  "Sonuç gerçek dışı çıktı, okuma hatası olabilir; yok sayıldı.",
  "كانت النتيجة غير واقعية، ربما خطأ في القراءة؛ تم تجاهلها.",
  "Le résultat était irréaliste, sans doute une erreur de lecture ; il a été ignoré.",
  "Das Ergebnis war unrealistisch, vielleicht ein Lesefehler; es wurde ignoriert.",
  "Il risultato era irrealistico, forse un errore di lettura; è stato ignorato.",
  "結果が非現実的でした。読み取りミスの可能性があるため無視しました。",
  "결과가 비현실적이었습니다. 읽기 오류일 수 있어 무시했습니다.",
  "El resultado era irreal, quizá un error de lectura; se ignoró.",
  "O resultado foi irreal, talvez um erro de leitura; foi ignorado.")
k("tile.hp", "HEALTH", "CAN", "الصحة", "VIE", "LEBEN", "VITA", "体力", "체력", "VIDA", "VIDA")
k("tile.heal", "HEALING", "İYİLEŞME", "الشفاء", "SOIN", "HEILUNG", "CURA", "回復", "회복", "CURACIÓN", "CURA")
k("last.ifright", "If you take the right one:", "Sağdakini alırsan:", "إذا أخذت اليمنى:", "Si tu prends celle de droite :",
  "Wenn du die rechte nimmst:", "Se prendi quella a destra:", "右を取った場合：", "오른쪽을 고르면:", "Si tomas la de la derecha:", "Se pegar a da direita:")
k("last.assume",
  "The app assumes the advised card was chosen. If you chose the other one, correct it here:",
  "Uygulama önerilenin seçildiğini varsayar. Farklısını seçtiysen buradan düzelt:",
  "يفترض التطبيق أنك اخترت البطاقة المقترحة. إذا اخترت الأخرى فصحّح ذلك هنا:",
  "L'appli suppose que la carte conseillée a été choisie. Si tu as pris l'autre, corrige ici :",
  "Die App nimmt an, dass die empfohlene Karte gewählt wurde. Hast du die andere genommen, korrigiere es hier:",
  "L'app presume che tu abbia scelto la carta consigliata. Se hai preso l'altra, correggi qui:",
  "アプリはおすすめのカードが選ばれたとみなします。違う方を選んだ場合はここで直してください：",
  "앱은 추천한 카드를 골랐다고 가정합니다. 다른 카드를 골랐다면 여기서 고치세요:",
  "La app supone que elegiste la carta aconsejada. Si elegiste la otra, corrígelo aquí:",
  "O app supõe que a carta recomendada foi escolhida. Se escolheu a outra, corrija aqui:")
k("last.kept", "I KEPT THE LEFT ONE", "SOLDAKİNİ TUTTUM", "احتفظت باليسرى", "J'AI GARDÉ LA GAUCHE", "LINKE BEHALTEN",
  "HO TENUTO LA SINISTRA", "左を残した", "왼쪽을 유지함", "ME QUEDÉ LA IZQUIERDA", "FIQUEI COM A ESQUERDA")
k("last.took", "I TOOK THE RIGHT ONE", "SAĞDAKİNİ SEÇTİM", "أخذت اليمنى", "J'AI PRIS LA DROITE", "RECHTE GENOMMEN",
  "HO PRESO LA DESTRA", "右を取った", "오른쪽을 골랐음", "TOMÉ LA DERECHA", "PEGUEI A DIREITA")
k("last.auto.right", "Auto-picked: the right one", "Oto seçildi: sağdaki", "اختير تلقائيًا: اليمنى", "Choisi automatiquement : celle de droite",
  "Automatisch gewählt: die rechte", "Scelta automatica: quella a destra", "自動選択：右", "자동 선택: 오른쪽", "Elegida automáticamente: la derecha", "Escolha automática: a da direita")
k("last.auto.left", "Auto-picked: the left one (current)", "Oto seçildi: soldaki (mevcut)", "اختير تلقائيًا: اليسرى (الحالية)",
  "Choisi automatiquement : celle de gauche (actuelle)", "Automatisch gewählt: die linke (aktuelle)", "Scelta automatica: quella a sinistra (attuale)",
  "自動選択：左（現状）", "자동 선택: 왼쪽 (현재)", "Elegida automáticamente: la izquierda (actual)", "Escolha automática: a da esquerda (atual)")
k("save.ok", "Saved: {0}", "Kaydedildi: {0}", "تم الحفظ: {0}", "Enregistré : {0}", "Gespeichert: {0}", "Salvato: {0}", "保存しました：{0}", "저장됨: {0}", "Guardado: {0}", "Salvo: {0}")
k("save.none", "No Pick One screen to save", "Kaydedilecek Pick One ekranı yok", "لا توجد شاشة Pick One لحفظها",
  "Aucun écran Pick One à enregistrer", "Kein Pick One zum Speichern", "Nessuna schermata Pick One da salvare",
  "保存するPick One画面がありません", "저장할 Pick One 화면이 없습니다", "No hay pantalla Pick One que guardar", "Nenhuma tela Pick One para salvar")
k("save.partial",
  "This screen was not fully read, so it was not saved. The slot's next Pick One will put it right.",
  "Bu ekran tam okunamamıştı, eksik kaydetmemek için kaydedilmedi. Aynı slotun bir sonraki Pick One ekranı kendini düzeltecek.",
  "لم تُقرأ هذه الشاشة كاملة، لذا لم تُحفظ. سيصححها Pick One التالي لنفس الموضع.",
  "Cet écran n'a pas été lu en entier, il n'a donc pas été enregistré. Le prochain Pick One de cet emplacement corrigera.",
  "Dieser Bildschirm wurde nicht vollständig gelesen und daher nicht gespeichert. Das nächste Pick One dieses Slots korrigiert es.",
  "Questa schermata non è stata letta del tutto, quindi non è stata salvata. Il prossimo Pick One di questo slot la correggerà.",
  "この画面は完全に読めなかったため保存していません。同じ部位の次のPick Oneで直ります。",
  "이 화면은 완전히 읽지 못해 저장하지 않았습니다. 같은 부위의 다음 Pick One에서 바로잡힙니다.",
  "Esta pantalla no se leyó entera, así que no se guardó. El próximo Pick One de esta ranura lo corregirá.",
  "Esta tela não foi lida por inteiro, então não foi salva. O próximo Pick One deste slot vai corrigir.")
k("save.fail", "Could not save", "Kaydedilemedi", "تعذر الحفظ", "Échec de l'enregistrement", "Speichern fehlgeschlagen", "Impossibile salvare",
  "保存できませんでした", "저장하지 못했습니다", "No se pudo guardar", "Não foi possível salvar")
k("last.raw", "Raw text read", "Okunan ham metin", "النص الخام المقروء", "Texte brut lu", "Gelesener Rohtext", "Testo grezzo letto",
  "読み取った生テキスト", "읽은 원본 텍스트", "Texto en bruto leído", "Texto bruto lido")
k("last.left", "Left", "Sol", "اليسرى", "Gauche", "Links", "Sinistra", "左", "왼쪽", "Izquierda", "Esquerda")
k("last.right", "Right", "Sağ", "اليمنى", "Droite", "Rechts", "Destra", "右", "오른쪽", "Derecha", "Direita")

# ---- hero tab ----
k("exp.title", "EXPECTED VALUES", "BEKLENEN DEĞERLER", "القيم المتوقعة", "VALEURS ATTENDUES", "ERWARTETE WERTE", "VALORI ATTESI",
  "期待値", "예상 수치", "VALORES ESPERADOS", "VALORES ESPERADOS")
k("exp.hit", "NORMAL HIT", "NORMAL VURUŞ", "الضربة العادية", "COUP NORMAL", "NORMALER TREFFER", "COLPO NORMALE", "通常攻撃", "일반 타격", "GOLPE NORMAL", "GOLPE NORMAL")
k("exp.crit", "CRIT HIT", "CRIT VURUŞU", "الضربة الحرجة", "COUP CRITIQUE", "KRIT-TREFFER", "COLPO CRITICO", "クリティカル", "치명타", "GOLPE CRÍTICO", "GOLPE CRÍTICO")
k("exp.dps", "DPS / S", "DPS / SN", "DPS / ث", "DPS / S", "DPS / S", "DPS / S", "DPS / 秒", "DPS / 초", "DPS / S", "DPS / S")
k("exp.heal", "HEALING / S", "İYİLEŞME / SN", "الشفاء / ث", "SOIN / S", "HEILUNG / S", "CURA / S", "回復 / 秒", "회복 / 초", "CURACIÓN / S", "CURA / S")
k("exp.asdh", "ATTACK · DOUBLE", "SALDIRI · DOUBLE", "الهجوم · DOUBLE", "ATTAQUE · DOUBLE", "ANGRIFF · DOUBLE", "ATTACCO · DOUBLE",
  "攻撃 · DOUBLE", "공격 · DOUBLE", "ATAQUE · DOUBLE", "ATAQUE · DOUBLE")
k("rune.best",
  "best layout",
  "en iyi dizilim",
  "أفضل توزيع",
  "meilleure répartition",
  "beste Verteilung",
  "disposizione migliore",
  "最適な配置",
  "최적 배치",
  "mejor reparto",
  "melhor distribuição")
k("rune.bestnow",
  "already the best",
  "zaten en iyisi",
  "الأفضل بالفعل",
  "déjà la meilleure",
  "schon die beste",
  "già la migliore",
  "すでに最適",
  "이미 최적",
  "ya es la mejor",
  "já é a melhor")
k("rune.title", "RUNES", "RÜNLER", "الرونات", "RUNES", "RUNEN", "RUNE", "ルーン", "룬", "RUNAS", "RUNAS")
k("rune.info", "Updates by itself when you open the Enchantment screen.", "Enchantment ekranını açınca kendiliğinden güncellenir.",
  "يتحدّث تلقائيًا عند فتح شاشة Enchantment.", "Se met à jour tout seul quand tu ouvres l'écran Enchantment.",
  "Aktualisiert sich von selbst, wenn du den Enchantment-Bildschirm öffnest.", "Si aggiorna da solo quando apri la schermata Enchantment.",
  "Enchantment画面を開くと自動で更新されます。", "Enchantment 화면을 열면 자동으로 갱신됩니다.",
  "Se actualiza solo al abrir la pantalla Enchantment.", "Atualiza sozinho quando você abre a tela Enchantment.")
k("rune.change", "{0} +{1}→+{2}", "{0} +{1}→+{2}", "{0} +{1}←+{2}", "{0} +{1}→+{2}", "{0} +{1}→+{2}", "{0} +{1}→+{2}",
  "{0} +{1}→+{2}", "{0} +{1}→+{2}", "{0} +{1}→+{2}", "{0} +{1}→+{2}")
k("pets.title", "PETS", "PETLER", "الرفاق", "FAMILIERS", "BEGLEITER", "COMPAGNI", "ペット", "펫", "MASCOTAS", "MASCOTES")
k("pets.total", "Total: Damage {0} · Health {1}", "Toplam: Hasar {0} · Can {1}", "المجموع: الضرر {0} · الصحة {1}",
  "Total : dégâts {0} · vie {1}", "Gesamt: Schaden {0} · Leben {1}", "Totale: danni {0} · vita {1}", "合計：ダメージ {0} · 体力 {1}",
  "합계: 피해 {0} · 체력 {1}", "Total: daño {0} · vida {1}", "Total: dano {0} · vida {1}")
k("pets.info",
  "Damage / health. Every pet counts even when not equipped; opening a pet's popup updates it. ★ = equipped (fights with its skill in PvP; after changing pets, open the new pet's popup once).",
  "Hasar / can. Takılı olmasa da her pet sayılır; pet penceresini açınca kendiliğinden güncellenir. ★ = takılı (PvP'de yeteneğiyle savaşır; pet değiştirince yeni petin penceresini bir kez aç).",
  "الضرر / الصحة. كل رفيق يُحسب حتى لو لم يكن مجهزًا؛ فتح نافذته يحدّثه. ★ = مجهز (يقاتل بمهارته في PvP؛ بعد تغيير الرفيق افتح نافذة الجديد مرة واحدة).",
  "Dégâts / vie. Chaque familier compte même non équipé ; ouvrir sa fenêtre le met à jour. ★ = équipé (combat avec sa compétence en PvP ; après un changement, ouvre une fois la fenêtre du nouveau).",
  "Schaden / Leben. Jeder Begleiter zählt, auch wenn er nicht ausgerüstet ist; sein Fenster zu öffnen aktualisiert ihn. ★ = ausgerüstet (kämpft im PvP mit seiner Fähigkeit; nach einem Wechsel das Fenster des neuen einmal öffnen).",
  "Danni / vita. Ogni compagno conta anche se non equipaggiato; aprirne la finestra lo aggiorna. ★ = equipaggiato (combatte con la sua abilità in PvP; dopo un cambio apri una volta la finestra del nuovo).",
  "ダメージ / 体力。装備していなくてもすべてのペットが計算されます。ペットのウィンドウを開くと更新されます。★ = 装備中（PvPでスキルを使って戦う。ペットを替えたら新しいペットのウィンドウを一度開いてください）。",
  "피해 / 체력. 장착하지 않아도 모든 펫이 계산됩니다. 펫 창을 열면 갱신됩니다. ★ = 장착 중 (PvP에서 스킬로 싸움. 펫을 바꾸면 새 펫의 창을 한 번 여세요).",
  "Daño / vida. Cada mascota cuenta aunque no esté equipada; abrir su ventana la actualiza. ★ = equipada (lucha con su habilidad en PvP; tras cambiar, abre una vez la ventana de la nueva).",
  "Dano / vida. Todo mascote conta mesmo sem estar equipado; abrir a janela dele atualiza. ★ = equipado (luta com sua habilidade no PvP; ao trocar, abra uma vez a janela do novo).")
k("gear.title", "EQUIPMENT", "EKİPMAN", "العتاد", "ÉQUIPEMENT", "AUSRÜSTUNG", "EQUIPAGGIAMENTO", "装備", "장비", "EQUIPO", "EQUIPAMENTO")
k("gear.info",
  "Updates by itself from Pick One, wing, cape and rune screens. Damage/health are shown without runes; the calculation adds them.",
  "Pick One, kanat, pelerin ve rün ekranlarından kendiliğinden güncellenir. Hasar/can rünsüz gösterilir; hesapta rün eklenir.",
  "يتحدّث تلقائيًا من شاشات Pick One والجناح والعباءة والرونات. يظهر الضرر/الصحة بدون الرونات، والحساب يضيفها.",
  "Se met à jour tout seul depuis les écrans Pick One, ailes, cape et runes. Dégâts/vie affichés sans les runes ; le calcul les ajoute.",
  "Aktualisiert sich selbst über Pick One, Flügel, Umhang und Runen. Schaden/Leben ohne Runen angezeigt; die Berechnung rechnet sie ein.",
  "Si aggiorna da solo dalle schermate Pick One, ali, mantello e rune. Danni/vita mostrati senza rune; il calcolo le aggiunge.",
  "Pick One、翼、マント、ルーンの画面から自動で更新されます。ダメージ/体力はルーンなしで表示し、計算ではルーンを加えます。",
  "Pick One, 날개, 망토, 룬 화면에서 자동으로 갱신됩니다. 피해/체력은 룬 없이 표시되며 계산에는 룬이 더해집니다.",
  "Se actualiza solo desde las pantallas de Pick One, alas, capa y runas. Daño/vida sin runas; el cálculo las añade.",
  "Atualiza sozinho pelas telas de Pick One, asas, capa e runas. Dano/vida aparecem sem runas; o cálculo as adiciona.")

# ---- log tab ----
k("log.title", "LOG", "GÜNLÜK", "السجل", "JOURNAL", "PROTOKOLL", "REGISTRO", "ログ", "기록", "REGISTRO", "REGISTRO")
k("log.empty", "Nothing logged yet.", "Henüz kayıt yok.", "لا توجد سجلات بعد.", "Rien dans le journal pour l'instant.", "Noch keine Einträge.",
  "Ancora nessuna voce.", "まだ記録はありません。", "아직 기록이 없습니다.", "Aún no hay registros.", "Ainda não há registros.")
# ---- bug report panel (log tab) ----
k("report.title", "REPORT A BUG", "HATA BİLDİR", "الإبلاغ عن خطأ", "SIGNALER UN BUG", "FEHLER MELDEN", "SEGNALA UN BUG", "不具合を報告", "버그 신고", "INFORMAR DE UN ERROR", "RELATAR UM ERRO")
k("report.what", "What happened?", "Ne oldu?", "ماذا حدث؟", "Que s'est-il passé ?", "Was ist passiert?", "Che cosa è successo?", "何が起きましたか？", "무슨 일이 있었나요?", "¿Qué pasó?", "O que aconteceu?")
k("report.photos", "Photos", "Fotoğraflar", "الصور", "Photos", "Fotos", "Foto", "写真", "사진", "Fotos", "Fotos")
k("report.add", "ADD", "EKLE", "إضافة", "AJOUTER", "HINZU", "AGGIUNGI", "追加", "추가", "AÑADIR", "ADICIONAR")
k("report.remove", "Remove photo", "Fotoğrafı kaldır", "إزالة الصورة", "Retirer la photo", "Foto entfernen", "Rimuovi foto", "写真を削除", "사진 삭제", "Quitar foto", "Remover foto")
k("report.prepare", "PREPARE REPORT", "RAPORU HAZIRLA", "جهّز التقرير", "PRÉPARER LE RAPPORT", "BERICHT ERSTELLEN", "PREPARA IL REPORT", "レポートを作成", "보고서 준비", "PREPARAR INFORME", "PREPARAR RELATÓRIO")
k("report.preparing", "PREPARING…", "HAZIRLANIYOR…", "جارٍ التجهيز…", "PRÉPARATION…", "WIRD ERSTELLT…", "PREPARAZIONE…", "作成中…", "준비 중…", "PREPARANDO…", "PREPARANDO…")
k("report.info",
  "Your message, the photos, the last 7 days of records with some small screenshots, and a blocky recording of the screen from the app's last minutes are encrypted. Only the developer can open the file. Opening an issue needs a GitHub account.",
  "Mesajınız, fotoğraflar, son 7 günün kaydı ile bazı küçük ekran görüntüleri ve uygulamanın son dakikalarından karelenmiş bir ekran kaydı şifrelenir. Dosyayı yalnız geliştirici açabilir. Issue açmak için GitHub hesabı gerekir.",
  "تُشفَّر رسالتك والصور وسجلات آخر 7 أيام مع بعض لقطات الشاشة الصغيرة، وتسجيل للشاشة على هيئة مربعات من الدقائق الأخيرة لعمل التطبيق. لا يستطيع فتح الملف إلا المطوّر. يتطلب فتح issue حسابًا على GitHub.",
  "Ton message, les photos, les enregistrements des 7 derniers jours avec quelques petites captures d'écran et un enregistrement en mosaïque de l'écran pendant les dernières minutes de l'appli sont chiffrés. Seul le développeur peut ouvrir le fichier. Ouvrir une issue demande un compte GitHub.",
  "Deine Nachricht, die Fotos, die Aufzeichnungen der letzten 7 Tage mit einigen kleinen Screenshots und eine grob gerasterte Bildschirmaufzeichnung aus den letzten Minuten der App werden verschlüsselt. Nur der Entwickler kann die Datei öffnen. Für ein Issue brauchst du ein GitHub-Konto.",
  "Il tuo messaggio, le foto, le registrazioni degli ultimi 7 giorni con alcune piccole schermate e una registrazione a mosaico dello schermo degli ultimi minuti dell'app vengono cifrati. Solo lo sviluppatore può aprire il file. Per aprire una issue serve un account GitHub.",
  "メッセージ、写真、過去7日間の記録（小さなスクリーンショットを含む）、アプリが動いていた直近数分間のモザイク状の画面記録は暗号化されます。ファイルを開けるのは開発者だけです。issueを作成するにはGitHubアカウントが必要です。",
  "메시지, 사진, 작은 스크린샷이 포함된 최근 7일간의 기록, 앱이 마지막 몇 분 동안 남긴 모자이크 화면 기록이 암호화됩니다. 파일은 개발자만 열 수 있습니다. issue를 만들려면 GitHub 계정이 필요합니다.",
  "Tu mensaje, las fotos, los registros de los últimos 7 días con algunas capturas pequeñas y una grabación en mosaico de la pantalla de los últimos minutos de la app se cifran. Solo el desarrollador puede abrir el archivo. Para abrir una issue hace falta una cuenta de GitHub.",
  "Sua mensagem, as fotos, os registros dos últimos 7 dias com algumas capturas pequenas e uma gravação em mosaico da tela dos últimos minutos do app são criptografados. Só o desenvolvedor pode abrir o arquivo. Para abrir uma issue é preciso uma conta no GitHub.")
k("report.saved", "Report saved.", "Rapor kaydedildi.", "تم حفظ التقرير.", "Rapport enregistré.", "Bericht gespeichert.", "Report salvato.", "レポートを保存しました。", "보고서를 저장했습니다.", "Informe guardado.", "Relatório salvo.")
k("report.attach",
  "On the GitHub page, tap the file area and pick this file.",
  "GitHub sayfasında dosya ekleme alanına dokunun ve bu dosyayı seçin.",
  "في صفحة GitHub، المس منطقة إرفاق الملفات واختر هذا الملف.",
  "Sur la page GitHub, touche la zone des fichiers et choisis ce fichier.",
  "Tippe auf der GitHub-Seite auf den Dateibereich und wähle diese Datei.",
  "Nella pagina di GitHub, tocca l'area dei file e scegli questo file.",
  "GitHubのページでファイル添付の欄をタップし、このファイルを選んでください。",
  "GitHub 페이지에서 파일 첨부 영역을 누르고 이 파일을 선택하세요.",
  "En la página de GitHub, toca la zona de archivos y elige este archivo.",
  "Na página do GitHub, toque na área de arquivos e escolha este arquivo.")
k("report.new", "NEW REPORT", "YENİ RAPOR", "تقرير جديد", "NOUVEAU RAPPORT", "NEUER BERICHT", "NUOVO REPORT", "新しいレポート", "새 보고서", "NUEVO INFORME", "NOVO RELATÓRIO")
k("report.fail", "Report could not be made: {0}", "Rapor hazırlanamadı: {0}", "تعذّر إعداد التقرير: {0}", "Rapport impossible : {0}",
  "Bericht fehlgeschlagen: {0}", "Report non creato: {0}", "レポートを作れませんでした：{0}", "보고서를 만들지 못했습니다: {0}",
  "No se pudo crear el informe: {0}", "Não foi possível criar o relatório: {0}")
k("report.toolarge",
  "The photos do not fit in one file. Remove some photos.",
  "Fotoğraflar tek dosyaya sığmıyor. Birkaç fotoğrafı çıkarın.",
  "الصور لا تتسع في ملف واحد. أزل بعض الصور.",
  "Les photos ne tiennent pas dans un seul fichier. Retire quelques photos.",
  "Die Fotos passen nicht in eine Datei. Entferne ein paar Fotos.",
  "Le foto non entrano in un solo file. Rimuovi qualche foto.",
  "写真が1つのファイルに収まりません。何枚か削除してください。",
  "사진이 파일 하나에 들어가지 않습니다. 사진을 몇 장 빼세요.",
  "Las fotos no caben en un solo archivo. Quita algunas fotos.",
  "As fotos não cabem em um só arquivo. Remova algumas fotos.")
k("report.notsaved", "The report was not saved.", "Rapor kaydedilmedi.", "لم يُحفظ التقرير.", "Le rapport n'a pas été enregistré.", "Der Bericht wurde nicht gespeichert.",
  "Il report non è stato salvato.", "レポートは保存されませんでした。", "보고서가 저장되지 않았습니다.", "El informe no se guardó.", "O relatório não foi salvo.")
k("report.nobrowser", "No browser found. Open this page: {0}", "Tarayıcı bulunamadı. Bu sayfayı açın: {0}", "لم يُعثر على متصفح. افتح هذه الصفحة: {0}",
  "Aucun navigateur trouvé. Ouvre cette page : {0}", "Kein Browser gefunden. Öffne diese Seite: {0}", "Nessun browser trovato. Apri questa pagina: {0}",
  "ブラウザが見つかりません。このページを開いてください：{0}", "브라우저를 찾을 수 없습니다. 이 페이지를 여세요: {0}",
  "No se encontró un navegador. Abre esta página: {0}", "Nenhum navegador encontrado. Abra esta página: {0}")
k("toast.overlayfirst", "Allow display over other apps first", "Önce üstte gösterme iznini ver", "اسمح أولًا بالظهور فوق التطبيقات الأخرى",
  "Autorise d'abord l'affichage par-dessus les autres applis", "Erlaube zuerst das Einblenden über anderen Apps", "Consenti prima la sovrapposizione alle altre app",
  "先に「他のアプリの上に表示」を許可してください", "먼저 다른 앱 위에 표시를 허용하세요", "Primero permite mostrar sobre otras apps", "Primeiro permita sobrepor outros apps")
k("toast.nocapture", "Screen capture was not allowed", "Ekran okuma izni verilmedi", "لم يُسمح بالتقاط الشاشة", "La capture d'écran n'a pas été autorisée",
  "Bildschirmaufnahme wurde nicht erlaubt", "Acquisizione schermo non consentita", "画面キャプチャが許可されませんでした", "화면 캡처가 허용되지 않았습니다",
  "No se permitió capturar la pantalla", "A captura de tela não foi permitida")
k("toast.started", "Started. You can switch to the game.", "Başladı. Oyuna geçebilirsin.", "بدأ التشغيل. يمكنك الانتقال إلى اللعبة.",
  "C'est parti. Tu peux passer au jeu.", "Gestartet. Du kannst ins Spiel wechseln.", "Avviato. Puoi passare al gioco.",
  "開始しました。ゲームに切り替えてください。", "시작했습니다. 게임으로 전환하세요.", "Iniciado. Ya puedes ir al juego.", "Iniciado. Pode ir para o jogo.")
k("notif.channel", "Screen reading", "Ekran okuma", "قراءة الشاشة", "Lecture de l'écran", "Bildschirm lesen", "Lettura dello schermo",
  "画面の読み取り", "화면 읽기", "Lectura de pantalla", "Leitura da tela")
k("notif.title", "Facts of Dungeon Rush is running", "Facts of Dungeon Rush çalışıyor", "Facts of Dungeon Rush يعمل", "Facts of Dungeon Rush est actif", "Facts of Dungeon Rush läuft",
  "Facts of Dungeon Rush è attivo", "Facts of Dungeon Rushが動作中", "Facts of Dungeon Rush 실행 중", "Facts of Dungeon Rush está activo", "Facts of Dungeon Rush está ativo")
k("notif.text", "Watching the game screen", "Oyun ekranı izleniyor", "يراقب شاشة اللعبة", "Surveille l'écran du jeu", "Beobachtet den Spielbildschirm",
  "Osserva lo schermo del gioco", "ゲーム画面を見ています", "게임 화면을 보는 중", "Vigilando la pantalla del juego", "Observando a tela do jogo")
k("notif.stop", "Stop", "Durdur", "إيقاف", "Arrêter", "Stopp", "Ferma", "停止", "중지", "Detener", "Parar")
