package com.nuvio.tv.core.player

import com.nuvio.tv.core.build.AppFeaturePolicy
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.data.local.StreamAutoPlaySource
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamDebridCacheState

object StreamAutoPlaySelector {
    /**
     * 666TVF : ordre des sources dans « Tous » et dans les pastilles : celui choisi
     * dans Outils 666 → « Ordre des cavaliers » (par défaut Comet666 d'abord).
     * Les autres sources gardent leur ordre, après celles-ci.
     */
    val PLUGIN_666_ORDER: List<String> get() = com.nuvio.tv.core.tools.PluginOrder666.order

    fun plugin666Rank(name: String): Int =
        PLUGIN_666_ORDER.indexOfFirst { it.equals(com.nuvio.tv.core.tools.PluginOrder666.canonical(name), ignoreCase = true) }
            .let { if (it < 0) Int.MAX_VALUE else it }

    fun orderAddonStreams(
        streams: List<AddonStreams>,
        installedOrder: List<String>
    ): List<AddonStreams> {
        if (streams.isEmpty()) return streams

        val addonRankByName = HashMap<String, Int>(installedOrder.size)
        installedOrder.forEachIndexed { index, addonName ->
            if (addonName !in addonRankByName) {
                addonRankByName[addonName] = index
            }
        }

        val (directDebridEntries, remainingEntries) = streams.partition {
            it.streams.any { stream -> stream.isDirectDebrid() }
        }
        if (installedOrder.isEmpty()) {
            return (directDebridEntries + remainingEntries).sortedBy { plugin666Rank(it.addonName) }.map(::dvOnlyLast666).map(::learnedLast666).map(::otherFilmLast666).map(::otherEpisodeLast666)
        }
        val (addonEntries, pluginEntries) = remainingEntries.partition { it.addonName in addonRankByName }
        val orderedAddons = addonEntries.sortedBy { addonRankByName.getValue(it.addonName) }
        return (directDebridEntries + orderedAddons + pluginEntries).sortedBy { plugin666Rank(it.addonName) }.map(::dvOnlyLast666).map(::learnedLast666).map(::otherFilmLast666).map(::otherEpisodeLast666)
    }

    /**
     * 666TVF : dans une source (ou un dépôt regroupé « Les 4 cavaliers »), l'ordre des cavaliers
     * choisi dans Outils 666, puis le Dolby Vision sans HDR en bas (image violette, 28/10).
     */
    /**
     * 14/12 (David : enregistré « Runner » (2026, Alan Ritchson)… c'était « The Runner » (2026, Gal Gadot)) : les
     * sources cherchent par titre + année, et deux films de 2026 ont presque le même nom. Tous les noms connus du
     * film affiché (titre, original, français, Québec… via Titres666).
     */
    @Volatile var filmTitleHint666: Set<String> = emptySet()

    private fun norm666(s: String): List<String> =
        java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("""\p{M}+"""), "").replace(Regex("""[^a-z0-9]+"""), " ").trim()
            .split(' ').filter { it.isNotBlank() }

    private fun titleWords666(t: String) = norm666(t.replace(Regex("""\s*\(\d{4}\)\s*$"""), ""))

    /** Les mots du nom de fichier avant l'année (null s'il n'y a pas d'année). */
    private fun fileTitle666(filename: String): List<String>? {
        val words = norm666(filename)
        val y = words.indexOfFirst { it.length == 4 && it.toIntOrNull()?.let { n -> n in 1920..2099 } == true }
        return if (y <= 0) null else words.subList(0, y)
    }

    /** Règle pure (testée) : le fichier porte exactement un des noms connus du film. */
    fun knownTitle666(filename: String, titles: Collection<String>): Boolean {
        val before = fileTitle666(filename) ?: return false
        return titles.any { titleWords666(it).let { t -> t.isNotEmpty() && t == before } }
    }

    /**
     * Règle pure (testée) : le fichier ne porte aucun des noms connus, mais l'un d'eux précédé d'autres mots
     * (« The Runner » pour « Runner ») → sans doute un autre film au titre proche. Un titre inconnu n'est pas jugé.
     */
    fun otherFilm666(filename: String, titles: Collection<String>): Boolean {
        val before = fileTitle666(filename) ?: return false
        val known = titles.map(::titleWords666).filter { it.isNotEmpty() }
        if (known.any { it == before }) return false
        return known.any { t -> before.size > t.size && before.takeLast(t.size) == t }
    }

    fun otherFilm666(filename: String, title: String): Boolean = otherFilm666(filename, listOf(title))

    /** 20/12 (Breeder 2026 → fichiers du Breeder de 2020) : l'année du film ouvert. */
    @Volatile var filmYearHint666: Int? = null

    /** 23/12 : le film ouvert est un film français encore au cinéma (VfWatcher666.frenchStillInCinema). */
    @Volatile var filmInCinema666: Boolean = false

    private val YEAR666 = Regex("""(?<![0-9])(19[2-9][0-9]|20[0-9][0-9])(?![0-9])""")

    /**
     * Règle pure (testée) — 20/12 : le nom du fichier porte une ou des années, et aucune à ±1 an du film
     * → un autre film du même nom (Breeder 2020 pour Breeder 2026). Sans année dans le nom : pas jugé.
     */
    fun otherYear666(text: String?, year: Int?): Boolean {
        if (year == null || text.isNullOrBlank()) return false
        val years = YEAR666.findAll(text).map { it.value.toInt() }.toList()
        return years.isNotEmpty() && years.none { kotlin.math.abs(it - year) <= 1 }
    }

    fun streamText666(s: Stream): String = s.behaviorHints?.filename?.takeIf { it.isNotBlank() }
        ?: listOfNotNull(s.title, s.description, s.name).joinToString(" ")

    /** Les fichiers d'un autre film au titre proche passent en bas, marqués « ⚠ Autre film ? ». */
    private fun otherFilmLast666(group: AddonStreams): AddonStreams {
        // 23/12 (Kraken) : film français encore au cinéma → aucun fichier ne peut être le bon
        if (filmInCinema666) return group.copy(streams = group.streams.map { st ->
            if (isDiag666(st) || st.name?.startsWith("⚠") == true) st else st.copy(name = "⚠ Autre film ? · " + (st.name ?: ""))
        })
        val titles = filmTitleHint666.takeIf { it.isNotEmpty() } ?: return group
        val year = filmYearHint666
        fun bad666(s: Stream) = otherFilm666(streamText666(s), titles) || otherYear666(streamText666(s), year)
        if (group.streams.none { bad666(it) }) return group
        val (bad, good) = group.streams.partition { bad666(it) }
        return group.copy(streams = good + bad.map { st ->
            if (st.name?.startsWith("⚠") == true) st else st.copy(name = "⚠ Autre film ? · " + (st.name ?: ""))
        })
    }

    private fun dvOnlyLast666(group: AddonStreams): AddonStreams {
        val mixed = group.streams.mapNotNull { cavalier666(it) }.distinct().size > 1
        if (!mixed && group.streams.none { isDvOnly(it) || isRemux(it) }) return group
        return group.copy(streams = group.streams.sortedWith(
            compareBy<Stream> { lastBucket666(it) }
                .thenBy { if (mixed) cavalier666(it)?.let(::plugin666Rank) ?: Int.MAX_VALUE else 0 }
        ))
    }

    /**
     * Règle pure (testée) — 26/11 (David) : les REMUX font du buffering même sur la Shield Pro
     * (débit énorme), contrairement aux BluRay encodés, même en 4K. 0 = normal, 1 = REMUX
     * (en bas de la liste), 2 = Dolby Vision sans HDR (tout en bas, image violette).
     */
    fun lastBucket666(stream: Stream): Int = when {
        isDvOnly(stream) -> 2
        noAv1666 && isAv1(stream) -> 2
        isRemux(stream) -> 1
        else -> 0
    }

    // 01/12 (2) : aussi « BDRemux » / « BDREMUX » (collé) et les disques complets (BDMV, COMPLETE.BLURAY) :
    // même débit énorme, même buffering
    private val REMUX = Regex("""(?i)(?<![a-z0-9])(?:bd|uhd|hd)?[ ._-]?remux(?![a-z0-9])|(?<![a-z0-9])(bdmv|bd[ ._-]?(?:25|50|66|100)|complete[ ._-]?(?:uhd[ ._-]?)?blu[ ._-]?ray|full[ ._-]?bd)(?![a-z0-9])""")

    /** 01/12 (2) — règle pure (testée) : un nom (ou un lien gardé) qui annonce un REMUX / un disque complet. */
    fun isRemuxText(text: String?): Boolean = !text.isNullOrBlank() && REMUX.containsMatchIn(text)

    // 01/12 (David : « que du Blu-ray, 4K ou 1080p peu importe ; en haut un REMUX s'est lancé et ça buffait »)
    private val BLURAY = Regex("""(?i)(?<![a-z0-9])(blu[ ._-]?ray|bdrip|brrip|bd[ ._-]?(?:rip|1080p|2160p)|bdlight|hdlight|uhd[ ._-]?bluray)(?![a-z0-9])""")
    private val WEB = Regex("""(?i)(?<![a-z0-9])(web[ ._-]?(?:dl|rip)?|webrip|hdtv|vod|nf|amzn|dsnp|atvp|hmax)(?![a-z0-9])""")

    /**
     * 01/12 — règle pure (testée) : 0 = Blu-ray encodé (4K ou 1080p), 1 = WEB / TV (seule source pour les
     * séries, la WWE et les films tout neufs), 2 = inconnu. Un REMUX n'est jamais rangé ici : il n'est
     * jamais lancé tout seul (voir neverAuto666).
     */
    fun blurayRank(stream: Stream): Int {
        val t = listOfNotNull(stream.name, stream.title, stream.description, stream.behaviorHints?.filename).joinToString(" ")
        return when {
            BLURAY.containsMatchIn(t) -> 0
            WEB.containsMatchIn(t) -> 1
            else -> 2
        }
    }

    /** 01/12 — règle pure (testée) : jamais lancé tout seul (lecture auto, lien suivant, reprise) : les REMUX. */
    fun neverAuto666(stream: Stream): Boolean = isRemux(stream)

    /** 26/11 : un REMUX (copie intégrale du Blu-ray, débit énorme). */
    fun isRemux(stream: Stream): Boolean =
        REMUX.containsMatchIn(listOfNotNull(stream.name, stream.title, stream.description, stream.behaviorHints?.filename).joinToString(" "))

    /**
     * 666TVF : le cavalier qui a fourni ce flux (Comet666, Lumio666…), même quand les plugins
     * sont regroupés par dépôt. Lu dans le groupe Binge « 666|<plugin>|<qualité> ».
     */
    fun cavalier666(stream: Stream): String? = cavalierFromBinge666(stream.behaviorHints?.bingeGroup)

    fun cavalierFromBinge666(bingeGroup: String?): String? {
        val id = bingeGroup?.takeIf { it.startsWith("666|") }?.split("|")?.getOrNull(1)?.takeIf { it.isNotBlank() } ?: return null
        return com.nuvio.tv.core.tools.PluginOrder666.DEFAULT.firstOrNull { it.equals(id, ignoreCase = true) } ?: id
    }

    /** 666TVF (07/11) : ligne d'info de Comet666 (enquête, diagnostic Matrix) — jamais lancée. */
    fun isDiag666(stream: Stream): Boolean =
        listOfNotNull(stream.url, stream.externalUrl).any { it.contains("diagnostic.invalid") }

    /** 19/11 : message montré quand on clique la ligne d'info d'un plugin (pas un lien). */
    fun diagClickMessage666(stream: Stream): String {
        val line = listOfNotNull(stream.title, stream.name, stream.description)
            .firstOrNull { it.isNotBlank() }?.lineSequence()?.firstOrNull()?.trim().orEmpty()
        return if (line.isEmpty()) "Ce n'est pas un lien : c'est une info du plugin" else "Ce n'est pas un lien : $line"
    }

    private fun isPlayable(stream: Stream): Boolean {
        // External URL streams (e.g. error pages, web links) are not playable.
        if (stream.isExternal()) return false
        if (isDiag666(stream)) return false
        when (stream.debridCacheStatus?.state) {
            StreamDebridCacheState.CHECKING,
            StreamDebridCacheState.NOT_CACHED,
            StreamDebridCacheState.UNKNOWN -> return false
            StreamDebridCacheState.CACHED,
            null -> Unit
        }
        return stream.getStreamUrl() != null || stream.isTorrent() || stream.isDirectDebrid()
    }



    private val SXE = Regex("""(?i)\bS(\d{1,2})[ ._-]?E(\d{1,3})(?:[ ._-]?(?:-|E)[ ._-]?E?(\d{1,3}))?""")
    private val NXN = Regex("""(?i)\b(\d{1,2})x(\d{2,3})\b""")

    /**
     * 666TV : 0 = le flux annonce bien l'épisode demandé, 1 = rien d'indiqué (pack, ou source
     * qui n'écrit pas l'épisode), 2 = le flux annonce un AUTRE épisode → à éviter en lecture auto.
     */
    fun episodeRank(stream: Stream, season: Int?, episode: Int?): Int {
        if (season == null || episode == null) return 0
        // 18/12 (Super Frank apprend) : lien d'un épisode voisin chez un cavalier qui numérote décalé → le bon
        if (isLearned666(stream)) return 0
        val text = listOfNotNull(stream.name, stream.title, stream.description, stream.behaviorHints?.filename)
            .joinToString(" ")
        val found = ArrayList<Triple<Int, Int, Int>>()
        SXE.findAll(text).forEach { m ->
            val s = m.groupValues[1].toIntOrNull() ?: return@forEach
            val e1 = m.groupValues[2].toIntOrNull() ?: return@forEach
            val e2 = m.groupValues[3].toIntOrNull() ?: e1
            found += Triple(s, e1, maxOf(e1, e2))
        }
        NXN.findAll(text).forEach { m ->
            val s = m.groupValues[1].toIntOrNull() ?: return@forEach
            val e = m.groupValues[2].toIntOrNull() ?: return@forEach
            found += Triple(s, e, e)
        }
        // 666TVF : émission datée (WWE Raw) : un fichier daté d'un autre jour est un autre épisode
        if (twinMismatch666(text, season, episode)) return 2
        if (dateMismatch(text, airDateFor(season, episode))) return 2
        if (found.isEmpty()) return 1
        return if (found.any { (s, a, b) -> s == season && episode in a..b }) 0 else 2
    }

    /**
     * 666TVF : date de diffusion de l'épisode en cours (posée par l'écran des flux, qui a la fiche).
     * Sert à reconnaître un vieux WWE Raw (2026.10.19 au lieu de 2026.10.26, 27/10).
     */
    @Volatile var airDateHint666: Triple<Int, Int, String>? = null

    /**
     * 17/12 (RAW 1752 « John Cena Classic ») : date posée par le calendrier au lancement. Elle passe avant celle de la
     * fiche de l'écran des flux (aiometadata datait l'épisode 51 du 21/12, une date dans le futur → rien ne se lançait).
     */
    @Volatile var calendarDate666: Triple<Int, Int, String>? = null

    fun calendarDateFor666(season: Int?, episode: Int?): String? =
        calendarDate666?.takeIf { it.first == season && it.second == episode }?.third

    /** Règle pure (testée) : une date de fiche dans le futur (plus d'un jour) pour un épisode qu'on lance est fausse. */
    fun usableAirDate666(released: String?, today: java.time.LocalDate = java.time.LocalDate.now()): String? {
        val d = released?.take(10)?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: return null
        return if (d.isAfter(today.plusDays(1))) null else d.toString()
    }

    fun airDateFor(season: Int?, episode: Int?): String? =
        airDateHint666?.takeIf { it.first == season && it.second == episode }?.third

    private val DATED = Regex("""\b(20\d\d)[ ._-](\d\d)[ ._-](\d\d)\b""")
    // 18/11 : dates à la française dans les noms de fichiers (WWE.RAW.16.11.2026.FRENCH…)
    private val DATED_DMY = Regex("""(?<!\d)(\d{1,2})[ ._/-](\d{1,2})[ ._/-](20\d\d)(?!\d)""")

    // 18/11 (bis) : dates écrites en toutes lettres (« WWE Raw du 16 Novembre 2026 », « Nov 16 2026 »)
    private val MONTHS = mapOf(
        "janvier" to 1, "janv" to 1, "jan" to 1, "january" to 1, "fevrier" to 2, "février" to 2, "fev" to 2, "fév" to 2, "feb" to 2, "february" to 2,
        "mars" to 3, "mar" to 3, "march" to 3, "avril" to 4, "avr" to 4, "apr" to 4, "april" to 4, "mai" to 5, "may" to 5,
        "juin" to 6, "jun" to 6, "june" to 6, "juillet" to 7, "juil" to 7, "jul" to 7, "july" to 7, "aout" to 8, "août" to 8, "aug" to 8, "august" to 8,
        "septembre" to 9, "sept" to 9, "sep" to 9, "september" to 9, "octobre" to 10, "oct" to 10, "october" to 10,
        "novembre" to 11, "nov" to 11, "november" to 11, "decembre" to 12, "décembre" to 12, "dec" to 12, "déc" to 12, "december" to 12
    )
    private val MONTH_RE = MONTHS.keys.sortedByDescending { it.length }.joinToString("|")
    private val DATED_DMONY = Regex("""(?<!\d)(\d{1,2})(?:er)?[ ._-]+($MONTH_RE)\.?[ ._-]+(20\d\d)(?!\d)""", RegexOption.IGNORE_CASE)
    private val DATED_MONDY = Regex("""\b($MONTH_RE)\.?[ ._-]+(\d{1,2})(?:st|nd|rd|th)?,?[ ._-]+(20\d\d)(?!\d)""", RegexOption.IGNORE_CASE)

    private fun month(name: String): Int? = MONTHS[name.lowercase()]

    private fun datesIn(text: String): List<java.time.LocalDate> =
        DATED_DMONY.findAll(text).mapNotNull { m ->
            runCatching { java.time.LocalDate.of(m.groupValues[3].toInt(), month(m.groupValues[2])!!, m.groupValues[1].toInt()) }.getOrNull()
        }.toList() + DATED_MONDY.findAll(text).mapNotNull { m ->
            runCatching { java.time.LocalDate.of(m.groupValues[3].toInt(), month(m.groupValues[1])!!, m.groupValues[2].toInt()) }.getOrNull()
        }.toList() +
        DATED.findAll(text).mapNotNull { m ->
            runCatching { java.time.LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }.getOrNull()
        }.toList() + DATED_DMY.findAll(text).mapNotNull { m ->
            runCatching { java.time.LocalDate.of(m.groupValues[3].toInt(), m.groupValues[2].toInt(), m.groupValues[1].toInt()) }.getOrNull()
        }.toList()

    /** Vrai si le texte porte une date qui n'est pas celle de l'épisode (± 1 jour 1/2). */
    fun dateMismatch(text: String, airDate: String?, tolerance: Long = 2): Boolean {
        val target = airDate?.take(10)?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: return false
        val dates = datesIn(text)
        if (dates.isEmpty()) return false
        // 18/11 (bis) : ± 2 jours (date américaine du lundi, date de mise en ligne, date de la fiche en heure
        // d'Europe…) ; un épisode hebdomadaire plus ancien est 7 jours avant, il reste écarté.
        return dates.none { kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(target, it)) <= tolerance }
    }

    /** 18/11 : message quand l'épisode daté n'a pas encore de fichier du bon jour (null si pas d'émission datée). */
    fun notYetMessage666(airDate: String?, title: String?): String? {
        val d = airDate?.take(10)?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: return null
        val name = title?.takeIf { it.isNotBlank() } ?: "Cet épisode"
        return "$name du ${"%02d/%02d".format(d.dayOfMonth, d.monthValue)} : pas encore de fichier VF daté de ce jour (aucun ancien épisode lancé, choisis dans la liste si tu le reconnais)"
    }

    const val UNDATED_666 = "⚠ Sans date ni n° d'épisode : sans doute un ANCIEN épisode"

    /**
     * 26/11 — règle pure (testée) : émission datée (date de diffusion connue) et lien qui ne porte ni date ni
     * SxxEyy (Lumio : « Wwe Raw Saison 34 (2026) » = le vieux Raw d'avant Money in the Bank) → on le dit dans la liste.
     */
    fun markUndated666(stream: Stream, season: Int?, episode: Int?): Stream {
        if (airDateFor(season, episode) == null) return stream
        if (episodeRank(stream, season, episode) != 1 || hasDate(textOf(stream))) return stream
        val base = stream.description ?: stream.title
        if (base?.startsWith(UNDATED_666) == true) return stream
        return stream.copy(description = UNDATED_666 + (base?.let { "\n$it" } ?: ""))
    }

    /**
     * 16/12 : l'écran des flux affiche une émission datée (WWE, UFC… : CalendarVfRule666.isDatedShow), même
     * quand la date de diffusion de l'épisode n'est pas connue.
     */
    @Volatile var datedShow666: Boolean = false

    /** Règle pure (testée) : les fichiers qui portent une date, le plus récent d'abord ; les autres écartés. */
    fun newestDatedFirst666(streams: List<Stream>): List<Stream> =
        streams.mapNotNull { st -> datesIn(textOf(st)).maxOrNull()?.let { st to it } }
            .sortedByDescending { it.second }.map { it.first }

    /**
     * Règle pure (testée) — 16/12 : pour une émission datée, un lien sans date (ni n° d'épisode) ou daté d'un
     * autre jour est sans doute un ancien épisode.
     */
    fun otherEpisode666(stream: Stream, season: Int?, episode: Int?, dated: Boolean, airDate: String?): Boolean {
        if (!dated && airDate == null) return false
        if (isLearned666(stream)) return false
        val text = textOf(stream)
        // 18/12 (Super Frank apprend) : ⚠ déjà accepté (regardé ≥ 10 min) chez ce cavalier pour cette série
        if (!hasDate(text) && com.nuvio.tv.core.tools.Savoir666.trustedNow(seriesHint666, cavalier666(stream))) return false
        if (twinMismatch666(text, season, episode)) return true
        if (airDate != null && dateMismatch(text, airDate)) return true
        return !hasDate(text) && (season == null || episode == null || episodeRank(stream, season, episode) != 0)
    }

    @Volatile var episodeHint666: Pair<Int, Int>? = null

    /** 18/12 : la série affichée (id IMDb), pour ce que Frank a appris d'elle (Savoir666). */
    @Volatile var seriesHint666: String? = null

    const val LEARNED_666 = "↔ Appris · "
    /** 23/12 : lien de l'épisode voisin (autre numérotation) qui porte la date du jour de l'émission. */
    const val RIGHT_DAY_666 = "📅 Bon jour · "
    fun isLearned666(stream: Stream): Boolean =
        stream.name?.let { it.startsWith(LEARNED_666) || it.startsWith(RIGHT_DAY_666) } == true

    /**
     * Règle pure (testée) — 23/12 (Raw : la fiche dit E51, Lumio et le calendrier disent E52 pour le même soir) :
     * le texte porte une date, et c'est celle de l'émission (± 2 jours).
     */
    fun rightDay666(text: String, airDate: String?, tolerance: Long = 2): Boolean =
        airDate != null && hasDate(text) && !dateMismatch(text, airDate, tolerance)

    /**
     * 01/01/2027 — règle pure (testée) : série quotidienne → SxxEyy exact, ou la date exacte (pas celle du voisin).
     * Un lien sans numéro ni date reste accepté comme avant, sauf s'il en existe des datés ([dated]).
     */
    fun rightDaily666(stream: Stream, text: String, season: Int, episode: Int, airDay: String, dated: Boolean): Boolean =
        episodeRank(stream, season, episode) == 0 || (if (hasDate(text)) rightDay666(text, airDay, 0) else !dated)

    /** 18/12 : dans un groupe, les cavaliers menteurs (VF) ou faibles à cette heure passent après les autres. */
    private fun learnedLast666(group: AddonStreams): AddonStreams {
        val series = seriesHint666
        val ranked = group.streams.withIndex().sortedWith(
            compareBy<IndexedValue<Stream>> { if (isLearned666(it.value)) 0 else 1 }
                .thenBy { com.nuvio.tv.core.tools.Savoir666.rankNow(series, cavalier666(it.value)) }
                .thenBy { it.index }
        ).map { it.value }
        return if (ranked == group.streams) group else group.copy(streams = ranked)
    }

    /**
     * 17/12 : deux épisodes datés le même jour dans la fiche (RAW 1751 du lundi 14, RAW 1752 du mardi 15, tous
     * deux « 15/12 ») : la date américaine exacte de chacun (« saison:épisode » → 2026-12-14 / 2026-12-15).
     * Pour eux, la marge de ± 2 jours ne suffit plus : le fichier doit porter le jour exact.
     */
    private val twins666 = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** 18/12 : gardé sur la Shield (Frank redémarre à chaque mise à jour et oubliait les jumeaux). */
    @Volatile var twinSaver666: ((Map<String, String>) -> Unit)? = null

    fun loadTwins666(saved: Map<String, String>) { twins666.putAll(saved) }

    fun rememberTwin666(season: Int, episode: Int, usDate: String) {
        if (twins666.size > 200) twins666.clear()
        if (twins666.put("$season:$episode", usDate) != usDate) runCatching { twinSaver666?.invoke(HashMap(twins666)) }
    }

    fun twinDateFor666(season: Int?, episode: Int?): String? =
        if (season == null || episode == null) null else twins666["$season:$episode"]

    /**
     * Règle pure (testée) : jumeau connu → seul un fichier daté du jour exact est le bon. 18/12 : un lien SANS date
     * (Lumio « WWE.Raw… S34E51 ») non plus : son numéro ne départage pas deux épisodes du même jour (il relançait le 1751).
     */
    fun twinMismatch666(text: String, season: Int?, episode: Int?): Boolean {
        val exact = twinDateFor666(season, episode)?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: return false
        return exact !in datesIn(text)
    }

    /**
     * Règle pure (testée) — 18/12 : le dernier lien gardé (« réutiliser le dernier lien ») d'une émission datée n'est
     * relancé que s'il porte une date qui convient (jumeaux : le jour exact). Sinon on refait le choix.
     */
    fun cachedLinkOk666(text: String, season: Int?, episode: Int?): Boolean {
        if (!datedShow666) return true
        if (datesIn(text).isEmpty()) return false
        if (twinMismatch666(text, season, episode)) return false
        return !dateMismatch(text, airDateFor(season, episode))
    }

    /**
     * Règle pure (testée) : jumeaux d'après la fiche (saison, épisode, date de sortie) — mémorisés par rememberTwin666.
     */
    fun noteTwinsFromMeta666(videos: List<Triple<Int, Int, String>>) {
        videos.filter { it.first > 0 && it.second > 0 && Regex("\\d{4}-\\d{2}-\\d{2}.*").matches(it.third) }
            .groupBy { it.first to it.third.take(10) }
            .filterValues { g -> g.map { it.second }.distinct().size > 1 }
            .forEach { (k, g) ->
                val base = java.time.LocalDate.parse(k.second).minusDays(1)
                g.map { it.second }.distinct().sorted().forEachIndexed { i, e -> rememberTwin666(k.first, e, base.plusDays(i.toLong()).toString()) }
            }
    }

    /** Les liens d'un autre épisode (émission datée) passent en bas, marqués « ⚠ Autre épisode ? ». */
    private fun otherEpisodeLast666(group: AddonStreams): AddonStreams {
        val ep = episodeHint666
        val air = airDateFor(ep?.first, ep?.second)
        if (!datedShow666 && air == null) return group
        val (bad, good) = group.streams.partition { otherEpisode666(it, ep?.first, ep?.second, datedShow666, air) }
        if (bad.isEmpty()) return group
        return group.copy(streams = good + bad.map { st ->
            if (st.name?.startsWith("⚠") == true) st else st.copy(name = "⚠ Autre épisode ? · " + (st.name ?: ""))
        })
    }

    /** 18/11 : le texte porte-t-il une date (émission datée comme WWE Raw) ? */
    fun hasDate(text: String): Boolean = datesIn(text).isNotEmpty()

    private fun textOf(stream: Stream): String =
        listOfNotNull(stream.name, stream.title, stream.description, stream.behaviorHints?.filename).joinToString(" ")

    /**
     * 18/11 (piège Raw) — règle pure (testée) : les flux qu'on a le droit de lancer tout seul pour CET
     * épisode. Avant : si aucun flux ne correspondait (le Raw de la semaine pas encore sorti), Frank
     * lançait quand même le premier… un vieux Raw. Maintenant : jamais un autre épisode ; et pour une
     * émission datée (date de diffusion connue, fichiers datés), seulement un fichier qui porte la bonne
     * date. Liste vide = rien à lancer (Frank le dit au lieu de lancer l'ancien).
     */
    fun playableForEpisode(streams: List<Stream>, season: Int?, episode: Int?): List<Stream> {
        if (season == null || episode == null) return streams
        val notOther = streams.filter { episodeRank(it, season, episode) < 2 }
        // 16/12 (Raw S34E50 lancé sur le vieux « WWE.Raw.Saison.34.2026 » de Lumio, la fiche n'avait pas de date) :
        // émission datée sans date de diffusion connue → seulement les fichiers datés, le plus récent d'abord.
        val air = airDateFor(season, episode) ?: return if (datedShow666) newestDatedFirst666(notOther) else notOther
        // 18/11 (bis, piège « Reprendre » Raw en haut) : si un fichier porte la bonne date, on ne garde que
        // ceux-là ; sinon les fichiers sans date restent permis (un fichier daté d'un autre jour, jamais).
        val rightDated = notOther.filter { episodeRank(it, season, episode) == 0 || hasDate(textOf(it)) && !dateMismatch(textOf(it), air) }
        // 25/11 (David : « il a encore lancé un vieil épisode ») : un fichier SANS date ne prouve pas qu'il est
        // de la semaine (c'était le trou). Émission datée → seulement un fichier du bon jour ; sinon rien n'est
        // lancé tout seul : Frank dit « pas encore » et la liste reste là pour choisir à la main.
        return rightDated
    }

    private val DV = Regex("""(?i)(?<![a-z0-9])(DV|DoVi|Dolby[ ._-]?Vision)(?![a-z0-9])""")
    private val HDR = Regex("""(?i)(?<![a-z0-9])(HDR|HDR10|HDR10\+|HDR10Plus|HLG)(?![a-z0-9])""")

    /**
     * 666TVF : Dolby Vision sans couche HDR10 de secours → image violette sur la Shield du bas
     * (28/10). Jamais lancé automatiquement, et rangé derrière les autres dans la liste.
     */
    fun isDvOnly(stream: Stream): Boolean {
        val text = listOfNotNull(stream.name, stream.title, stream.description, stream.behaviorHints?.filename)
            .joinToString(" ")
        return DV.containsMatchIn(text) && !HDR.containsMatchIn(text)
    }

    /** Ce que la lecture auto et le lien suivant ne lancent jamais (s'il existe autre chose). */
    fun autoPlayBlocked(stream: Stream, season: Int?, episode: Int?): Boolean =
        episodeRank(stream, season, episode) >= 2 || isDvOnly(stream) || (noAv1666 && isAv1(stream)) ||
            (season == null && filmInCinema666)

    /**
     * 12/12 (Rapport du haut : La Quatrième Dimension ne passe pas, « Libgav1VideoRenderer error » sur chaque lien) :
     * la Shield tube (32 bits, 2 Go) ne décode pas l'AV1. Sur elle, les liens AV1 vont tout en bas et ne sont jamais
     * lancés tout seuls s'il existe autre chose. Réglé au démarrage (NuvioApplication).
     */
    @Volatile var noAv1666: Boolean = false
    private val AV1 = Regex("""(?i)(?<![a-z0-9])av1(?![a-z0-9])""")
    fun isAv1Text(text: String?): Boolean = !text.isNullOrBlank() && AV1.containsMatchIn(text)
    fun isAv1(stream: Stream): Boolean =
        isAv1Text(listOfNotNull(stream.name, stream.title, stream.description, stream.behaviorHints?.filename).joinToString(" "))

    // 666TVF (11/11) : déjà prêt chez le debrid (⚡, [TB+], [RD+]…) → démarre tout de suite.
    // Malfaisante en VFQ : les liens pas encore en cache ne démarraient pas, ou après des minutes.
    private val CACHED_666 = Regex("""⚡|\[(?:TB|RD|AD|PM|DL|ED|OC)\s*\+\]|\[(?:TB|RD|AD|PM|DL|ED|OC)⚡\]|\bcached\b|\ben cache\b|⚡ ?prêt""", RegexOption.IGNORE_CASE)
    private val NOT_CACHED_666 = Regex("""⬇️|⏳|\bnot[ ._-]?cached\b|\buncached\b|\bdownload""", RegexOption.IGNORE_CASE)

    /** Règle pure (testée) : 0 = prêt chez le debrid, 1 = inconnu, 2 = à télécharger d'abord. */
    fun cacheRank(stream: Stream): Int {
        val text = listOfNotNull(stream.name, stream.title, stream.description).joinToString(" ")
        return when {
            NOT_CACHED_666.containsMatchIn(text) -> 2
            CACHED_666.containsMatchIn(text) -> 0
            else -> 1
        }
    }

    private fun isUncertainFrench(stream: Stream): Boolean =
        listOf(stream.name, stream.title, stream.description).any { it?.contains("VF ?") == true }

    /** 02/12 (étage 3) : le nom de fichier d'un lien (pour le Juge). */
    fun releaseName666(stream: Stream): String? =
        stream.behaviorHints?.filename?.takeIf { it.isNotBlank() }
            ?: stream.title?.lineSequence()?.firstOrNull()?.takeIf { it.isNotBlank() }
            ?: stream.name

    /**
     * 02/12 — règle pure (testée) : 0 = VF sûre (ou « VF ? » jugé VF par le Juge), 1 = « VF ? » pas encore jugé
     * ou jugé « ? », 2 = « VF ? » jugé VO / VOSTFR par le Juge.
     */
    fun frenchRank666(uncertain: Boolean, verdict: String?): Int = when {
        !uncertain -> 0
        verdict == "VF" -> 0
        verdict == "VO" || verdict == "VOSTFR" -> 2
        else -> 1
    }

    /** 02/12 : ce « VF ? » a été jugé sans VF (VO / VOSTFR) par le Juge. */
    fun judgedNotVf666(stream: Stream): Boolean =
        isUncertainFrench(stream) && frenchRank666(true, com.nuvio.tv.core.tools.Juge666.verdict(releaseName666(stream))) == 2

    /**
     * 02/12 (David : « jeter les VO et VOSTFR ») — règle pure (testée) : on cache les liens jugés sans VF,
     * SAUF si ça ne laissait plus aucun vrai lien (mieux vaut un lien douteux que rien). Renvoie la liste
     * affichée et le nombre de liens cachés.
     */
    fun <T> hideJudged666(items: List<T>, isDiag: (T) -> Boolean, judgedNotVf: (T) -> Boolean): Pair<List<T>, Int> {
        val kept = items.filter { isDiag(it) || !judgedNotVf(it) }
        val hidden = items.size - kept.size
        if (hidden == 0 || kept.none { !isDiag(it) }) return items to 0
        return kept to hidden
    }

    fun hideJudgedNotVf666(streams: List<Stream>): Pair<List<Stream>, Int> =
        hideJudged666(streams, { isDiag666(it) }, { judgedNotVf666(it) })

    private fun frenchRank(stream: Stream): Int {
        val uncertain = isUncertainFrench(stream)
        return frenchRank666(uncertain, if (uncertain) com.nuvio.tv.core.tools.Juge666.verdict(releaseName666(stream)) else null)
    }

    fun selectAutoPlayStream(
        streams: List<Stream>,
        mode: StreamAutoPlayMode,
        regexPattern: String,
        source: StreamAutoPlaySource,
        installedAddonNames: Set<String>,
        selectedAddons: Set<String>,
        selectedPlugins: Set<String>,
        preferredBingeGroup: String? = null,
        preferBingeGroupInSelection: Boolean = false,
        bingeGroupOnly: Boolean = false,
        season: Int? = null,
        episode: Int? = null
    ): Stream? {
        if (streams.isEmpty()) return null
        // 02/12 (étage 3) : les « VF ? » partent chez le Juge (en arrière-plan, pour la fois suivante)
        runCatching { com.nuvio.tv.core.tools.Juge666.note(streams.filter { isUncertainFrench(it) }.mapNotNull { releaseName666(it) }) }
        // 666TV : jamais de lecture auto d'un flux qui annonce un autre épisode.
        // 666TVF : ni un autre épisode (vieux WWE Raw), ni du Dolby Vision sans HDR (image violette).
        // 666TVF (10/11) : jamais de lecture auto d'un fichier déjà prouvé sans VF (4e dimension S03E08 :
        // la liste préchargée avait encore le pack S03 retenu comme « menteur » pendant le S03E07).
        val liars = com.nuvio.tv.core.tools.NoFrench666.cachedHashes()
        // 18/11 (piège Raw) : jamais de repli sur un autre épisode, même s'il n'y a que ça
        // 01/12 (David) : jamais un REMUX tout seul, même s'il n'y a que ça (la liste s'affiche à la place)
        val rightEpisode = playableForEpisode(streams, season, episode).filter { !neverAuto666(it) }
        if (rightEpisode.isEmpty()) return null
        val epStreams = rightEpisode.filter { !autoPlayBlocked(it, season, episode) &&
            (liars.isEmpty() || it.getEffectiveInfoHash()?.trim()?.lowercase() !in liars) &&
            !judgedNotVf666(it) }   // 02/12 : jamais de lecture auto d'un lien jugé sans VF (s'il y a autre chose)
        @Suppress("NAME_SHADOWING")
        val streams = if (epStreams.isNotEmpty()) epStreams else rightEpisode

        val effectiveSource = if (!AppFeaturePolicy.pluginsEnabled && source == StreamAutoPlaySource.ENABLED_PLUGINS_ONLY) {
            StreamAutoPlaySource.INSTALLED_ADDONS_ONLY
        } else {
            source
        }

        val sourceScopedStreams = when (effectiveSource) {
            StreamAutoPlaySource.ALL_SOURCES -> streams
            StreamAutoPlaySource.INSTALLED_ADDONS_ONLY -> streams.filter { it.addonName in installedAddonNames }
            StreamAutoPlaySource.ENABLED_PLUGINS_ONLY -> streams.filter { it.addonName !in installedAddonNames }
        }
        val candidateStreams = sourceScopedStreams.filter { stream ->
            val isAddonStream = stream.addonName in installedAddonNames
            if (isAddonStream) {
                selectedAddons.isEmpty() || stream.addonName in selectedAddons
            } else {
                selectedPlugins.isEmpty() || stream.addonName in selectedPlugins ||
                    selectedPlugins.any { com.nuvio.tv.core.tools.PluginOrder666.canonical(it).equals(com.nuvio.tv.core.tools.PluginOrder666.canonical(stream.addonName), true) }
            }
        }
        if (candidateStreams.isEmpty()) return null

        // Binge group matching takes priority over mode — even in MANUAL mode,
        // a persisted binge group should auto-play without showing the picker.
        val targetBingeGroup = preferredBingeGroup?.trim().orEmpty()
        if (preferBingeGroupInSelection && targetBingeGroup.isNotEmpty()) {
            // 01/12 (David : reprise depuis la morgue = titre qui pulse sans fin) : on reprenait le 1er lien du
            // même groupe sans regarder s'il est prêt chez le débrideur. Un lien « à télécharger » n'est jamais
            // repris d'office : on prend un lien prêt du même groupe, sinon la sélection normale.
            val bingeGroupMatch = candidateStreams
                .filter { stream -> stream.behaviorHints?.bingeGroup == targetBingeGroup && isPlayable(stream) }
                .sortedWith(compareBy<Stream> { cacheRank(it) }.thenBy { blurayRank(it) })
                .firstOrNull { cacheRank(it) < 2 }
            if (bingeGroupMatch != null) return bingeGroupMatch
            // When bingeGroupOnly is set (MANUAL mode with only binge-group
            // preference enabled), don't fall back to a non-matching stream —
            // return null so the caller shows the stream picker instead.
            if (bingeGroupOnly) return null
        }

        if (bingeGroupOnly) return null

        if (mode == StreamAutoPlayMode.MANUAL) return null

        return when (mode) {
            StreamAutoPlayMode.MANUAL -> null
            // 666TV : meilleure source d'abord — VF sûre avant « VF ? », puis la qualité
            // (ordre d'origine conservé à égalité).
            StreamAutoPlayMode.FIRST_STREAM -> candidateStreams
                .filter { isPlayable(it) }
                .sortedWith(
                    compareBy<Stream> { frenchRank(it) }
                        // 01/12 : un lien « à télécharger » chez le débrideur ne démarre pas tout de suite
                        // (titre qui pulse) : seulement s'il n'y a rien d'autre
                        .thenBy { if (cacheRank(it) == 2) 1 else 0 }
                        .thenBy { episodeRank(it, season, episode) }
                        // 01/12 (David) : un Blu-ray (4K ou 1080p) d'abord, puis le WEB
                        .thenBy { blurayRank(it) }
                        // 26/11 (David) : un REMUX seulement s'il n'y a rien d'autre (buffering)
                        .thenBy { if (isRemux(it)) 1 else 0 }
                        // 666TVF : équipe de release qui a déjà marché sur cette série
                        .thenBy { com.nuvio.tv.core.tools.Proven666.activeRank(it) }
                        // 6/12 (cerveau) : un cavalier qui rate souvent chez toi passe après les autres
                        .thenBy { com.nuvio.tv.core.tools.Cerveau666.cavalierRank(cavalier666(it)) }
                        // 18/12 (Super Frank apprend) : menteur sur la VF de cette série, ou faible à cette heure
                        .thenBy { com.nuvio.tv.core.tools.Savoir666.rankNow(seriesHint666, cavalier666(it)) }
                        // 666TVF (11/11) : un 1080p prêt passe avant un 4K à télécharger
                        .thenBy { cacheRank(it) }
                        .thenByDescending { it.qualityValue }
                )
                .firstOrNull()
            StreamAutoPlayMode.REGEX_MATCH -> {
                val pattern = regexPattern.trim()
 
                // Try to compile the user regex
                val userRegex = runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }.getOrNull()
                if (userRegex == null) return null

                // Auto-extract exclusion patterns from negative lookaheads
                val exclusionMatches = Regex("\\(\\?![^)]*?\\(([^)]+)\\)").findAll(pattern)

                val exclusionWords = exclusionMatches
                    .flatMap { match -> match.groupValues[1].split("|") }
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .toList()

                val excludeRegex = if (exclusionWords.isNotEmpty()) {
                    Regex("\\b(${exclusionWords.joinToString("|")})\\b", RegexOption.IGNORE_CASE)
                } else null

                // 1. Build list of ALL regex‑matching streams
                val matchingStreams = candidateStreams.filter { stream ->
                    if (!isPlayable(stream)) return@filter false

                    val searchableText = buildString {
                        append(stream.addonName).append(' ')
                        append(stream.name.orEmpty()).append(' ')
                        append(stream.title.orEmpty()).append(' ')
                        append(stream.description.orEmpty()).append(' ')
                        append(stream.getStreamUrl().orEmpty())
                        if (stream.isTorrent()) append(' ').append(stream.infoHash.orEmpty())
                    }

                    // Must match include pattern
                    if (!userRegex.containsMatchIn(searchableText)) return@filter false

                    // Must NOT match exclusion pattern
                    if (excludeRegex != null && excludeRegex.containsMatchIn(searchableText)) {
                        return@filter false
                    }

                    true
                }

                if (matchingStreams.isEmpty()) return null
                matchingStreams.firstOrNull { isPlayable(it) }
            }

        }
    }
}
