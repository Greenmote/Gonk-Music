package com.example.ytmusic

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.util.regex.Pattern

/**
 * Pure Kotlin parser/normalizer for YouTube Music InnerTube `WEB_REMIX` JSON responses.
 * Kept free of Android framework dependencies for straightforward unit testing.
 */
object InnerTubeParser {

    private val json = Json { ignoreUnknownKeys = true }
    private val apiKeyRegex = Pattern.compile("\"INNERTUBE_API_KEY\"\\s*:\\s*\"([^\"]+)\"")
    private val clientVersionRegex = Pattern.compile("\"INNERTUBE_CLIENT_VERSION\"\\s*:\\s*\"([^\"]+)\"")
    private val expireQueryRegex = Pattern.compile("[?&]expire=(\\d+)")

    fun parseJsonObject(raw: String): JsonObject =
        json.parseToJsonElement(raw).jsonObject

    /**
     * Extracts the public InnerTube API key and WEB_REMIX client version embedded in
     * music.youtube.com HTML (no user-configured API key required).
     */
    fun parseYtCfg(html: String): Pair<String?, String?> {
        val keyMatcher = apiKeyRegex.matcher(html)
        val versionMatcher = clientVersionRegex.matcher(html)
        val apiKey = if (keyMatcher.find()) keyMatcher.group(1) else null
        val version = if (versionMatcher.find()) versionMatcher.group(1) else null
        return apiKey to version
    }

    fun parseHomeResponse(root: JsonObject): Pair<List<YtMusicHomeShelf>, String?> {
        val shelves = mutableListOf<YtMusicHomeShelf>()

        val sectionList = findSectionListRenderer(root)
        val contents = sectionList?.obj("contents")?.let { null } ?: sectionList?.arr("contents")

        // Continuation response path
        val continuationContents = root
            .obj("continuationContents")
            ?.obj("sectionListContinuation")
        val effectiveContents = contents ?: continuationContents?.arr("contents")

        effectiveContents?.forEach { entry ->
            val obj = entry as? JsonObject ?: return@forEach
            obj.obj("musicCarouselShelfRenderer")?.let { shelf ->
                parseCarouselShelf(shelf)?.let { shelves.add(it) }
            }
            obj.obj("musicImmersiveCarouselShelfRenderer")?.let { shelf ->
                parseCarouselShelf(shelf)?.let { shelves.add(it) }
            }
            obj.obj("musicShelfRenderer")?.let { shelf ->
                parseMusicShelf(shelf)?.let { shelves.add(it) }
            }
        }

        val continuation = extractContinuationToken(sectionList)
            ?: extractContinuationToken(continuationContents)

        return shelves to continuation
    }

    fun parseSearchSuggestions(root: JsonObject): List<String> {
        val results = LinkedHashMap<String, String>()
        fun addSuggestion(raw: String?) {
            val cleaned = raw?.trim() ?: return
            if (cleaned.isNotEmpty()) {
                results.putIfAbsent(cleaned.lowercase(), cleaned)
            }
        }
        root.arr("contents")?.forEach { section ->
            val sectionObj = section as? JsonObject ?: return@forEach
            sectionObj.obj("searchSuggestionsSectionRenderer")
                ?.arr("contents")
                ?.forEach { item ->
                    val itemObj = item as? JsonObject ?: return@forEach
                    itemObj.obj("searchSuggestionRenderer")?.let { sr ->
                        addSuggestion(
                            sr.obj("navigationEndpoint")?.obj("searchEndpoint")?.str("query")
                                ?: sr.obj("suggestion")?.runsText()
                        )
                    }
                    itemObj.obj("historySuggestionRenderer")?.let { hr ->
                        addSuggestion(
                            hr.obj("navigationEndpoint")?.obj("searchEndpoint")?.str("query")
                                ?: hr.obj("suggestion")?.runsText()
                        )
                    }
                    itemObj.obj("musicResponsiveListItemRenderer")?.let { lr ->
                        val flexText = lr.arr("flexColumns")
                            ?.firstOrNull()
                            ?.let { it as? JsonObject }
                            ?.obj("musicResponsiveListItemFlexColumnRenderer")
                            ?.obj("text")
                            ?.runsText()
                        addSuggestion(flexText)
                    }
                }
        }
        return results.values.toList()
    }

    fun parseSearchResponse(
        root: JsonObject,
        query: String,
        filter: YtMusicSearchFilter
    ): YtMusicSearchResults {
        val items = mutableListOf<YtMusicShelfItem>()

        val sectionList = findSectionListRenderer(root)
        sectionList?.arr("contents")?.forEach { entry ->
            val obj = entry as? JsonObject ?: return@forEach

            // Top result card shelf
            obj.obj("musicCardShelfRenderer")?.let { card ->
                parseCardShelfTopResult(card)?.let { items.add(it) }
                card.arr("contents")?.forEach { sub ->
                    val subObj = sub as? JsonObject ?: return@forEach
                    subObj.obj("musicResponsiveListItemRenderer")?.let { renderer ->
                        parseResponsiveListItem(renderer)?.let { items.add(it) }
                    }
                }
            }

            // Standard search results shelf
            obj.obj("musicShelfRenderer")?.let { shelf ->
                shelf.arr("contents")?.forEach { sub ->
                    val subObj = sub as? JsonObject ?: return@forEach
                    subObj.obj("musicResponsiveListItemRenderer")?.let { renderer ->
                        parseResponsiveListItem(renderer)?.let { items.add(it) }
                    }
                }
            }
        }

        return YtMusicSearchResults(
            query = query,
            filter = filter,
            items = items.distinctBy { it.id }
        )
    }

    fun parseArtistResponse(root: JsonObject, browseId: String): YtMusicArtistPage {
        val header = root.obj("header")?.obj("musicImmersiveHeaderRenderer")
            ?: root.obj("header")?.obj("musicVisualHeaderRenderer")
        val name = header?.obj("title")?.runsText().orEmpty().ifBlank { "Artist" }
        val description = header?.obj("description")?.runsText()
        val subscriberCount = header
            ?.obj("subscriptionButton")
            ?.obj("subscribeButtonRenderer")
            ?.obj("subscriberCountText")
            ?.runsText()
            ?: header?.obj("subscriberCountText")?.runsText()
        val thumbnails = parseThumbnails(
            header?.obj("thumbnail")?.obj("musicThumbnailRenderer")?.obj("thumbnail")
                ?: header?.obj("foregroundThumbnail")?.obj("musicThumbnailRenderer")?.obj("thumbnail")
        )

        val topSongs = mutableListOf<YtMusicTrackItem>()
        val albums = mutableListOf<YtMusicAlbumItem>()
        val singles = mutableListOf<YtMusicAlbumItem>()
        val relatedArtists = mutableListOf<YtMusicArtistItem>()
        var albumsBrowseId: String? = null
        var albumsParams: String? = null
        var singlesBrowseId: String? = null
        var singlesParams: String? = null

        val sectionList = findSectionListRenderer(root)
        sectionList?.arr("contents")?.forEach { entry ->
            val obj = entry as? JsonObject ?: return@forEach
            obj.obj("musicShelfRenderer")?.let { shelf ->
                shelf.arr("contents")?.forEach { sub ->
                    val renderer = (sub as? JsonObject)?.obj("musicResponsiveListItemRenderer") ?: return@forEach
                    val parsed = parseResponsiveListItem(renderer)
                    if (parsed is YtMusicShelfItem.Track) {
                        topSongs.add(parsed.track)
                    }
                }
            }
            obj.obj("musicCarouselShelfRenderer")?.let { carousel ->
                val headerRenderer = carousel.obj("header")?.obj("musicCarouselShelfBasicHeaderRenderer")
                val title = headerRenderer
                    ?.obj("title")
                    ?.runsText()
                    .orEmpty()
                    .lowercase()
                val moreBrowse = headerRenderer
                    ?.obj("moreContentButton")
                    ?.obj("buttonRenderer")
                    ?.obj("navigationEndpoint")
                    ?.obj("browseEndpoint")
                    ?: headerRenderer
                        ?.obj("title")
                        ?.arr("runs")
                        ?.firstOrNull()
                        ?.let { (it as? JsonObject)?.obj("navigationEndpoint")?.obj("browseEndpoint") }
                val moreId = moreBrowse?.str("browseId")
                val moreParams = moreBrowse?.str("params")
                if (!moreId.isNullOrBlank()) {
                    if (title.contains("single")) {
                        singlesBrowseId = moreId
                        singlesParams = moreParams
                    } else if (title.contains("album")) {
                        albumsBrowseId = moreId
                        albumsParams = moreParams
                    }
                }
                carousel.arr("contents")?.forEach { sub ->
                    val twoRow = (sub as? JsonObject)?.obj("musicTwoRowItemRenderer") ?: return@forEach
                    when (val item = parseTwoRowItem(twoRow)) {
                        is YtMusicShelfItem.Album -> {
                            val fixedAlbum = if (item.album.artists.isEmpty() && name.isNotBlank()) {
                                item.album.copy(artists = listOf(YtMusicArtistRef(name, browseId)))
                            } else {
                                item.album
                            }
                            if (title.contains("single")) singles.add(fixedAlbum)
                            else albums.add(fixedAlbum)
                        }
                        is YtMusicShelfItem.Artist -> relatedArtists.add(item.artist)
                        is YtMusicShelfItem.Track -> topSongs.add(item.track)
                        else -> Unit
                    }
                }
            }
        }

        return YtMusicArtistPage(
            browseId = browseId,
            name = name,
            description = description,
            subscriberCountText = subscriberCount,
            thumbnails = thumbnails,
            topSongs = topSongs.distinctBy { it.videoId },
            albums = albums.distinctBy { it.browseId },
            singles = singles.distinctBy { it.browseId },
            relatedArtists = relatedArtists.distinctBy { it.browseId },
            albumsBrowseId = albumsBrowseId,
            albumsParams = albumsParams,
            singlesBrowseId = singlesBrowseId,
            singlesParams = singlesParams
        )
    }

    fun parseArtistDiscographyResponse(
        root: JsonObject,
        artistName: String,
        artistBrowseId: String
    ): List<YtMusicAlbumItem> {
        val results = mutableListOf<YtMusicAlbumItem>()
        val sectionList = findSectionListRenderer(root) ?: return emptyList()
        sectionList.arr("contents")?.forEach { entry ->
            val obj = entry as? JsonObject ?: return@forEach
            obj.obj("gridRenderer")?.arr("items")?.forEach { itemEl ->
                val twoRow = (itemEl as? JsonObject)?.obj("musicTwoRowItemRenderer") ?: return@forEach
                val parsed = parseTwoRowItem(twoRow)
                if (parsed is YtMusicShelfItem.Album) {
                    val fixed = if (parsed.album.artists.isEmpty() && artistName.isNotBlank()) {
                        parsed.album.copy(artists = listOf(YtMusicArtistRef(artistName, artistBrowseId)))
                    } else {
                        parsed.album
                    }
                    results.add(fixed)
                }
            }
            obj.obj("musicShelfRenderer")?.arr("contents")?.forEach { itemEl ->
                val renderer = (itemEl as? JsonObject)?.obj("musicResponsiveListItemRenderer") ?: return@forEach
                val parsed = parseResponsiveListItem(renderer)
                if (parsed is YtMusicShelfItem.Album) {
                    val fixed = if (parsed.album.artists.isEmpty() && artistName.isNotBlank()) {
                        parsed.album.copy(artists = listOf(YtMusicArtistRef(artistName, artistBrowseId)))
                    } else {
                        parsed.album
                    }
                    results.add(fixed)
                }
            }
        }
        return results.distinctBy { it.browseId }
    }

    fun parseAlbumResponse(root: JsonObject, browseId: String): YtMusicAlbumPage {
        val header = extractResponsiveOrDetailHeader(root)
        val title = header?.obj("title")?.runsText().orEmpty().ifBlank { "Album" }
        val subtitleRuns = header?.obj("subtitle")?.arr("runs")
        val straplineRuns = header?.obj("straplineTextOne")?.arr("runs")
        val yearRegex = Regex("^\\d{4}$")
        val nonArtistLabels = setOf("Album", "Single", "EP", "Song", "Video", "Explicit", "•")

        val artist = straplineRuns.extractArtistRefs().joinToString(", ") { it.name }.ifBlank {
            straplineRuns.nonSeparatorTexts()
                .filterNot { it in nonArtistLabels || yearRegex.matches(it) }
                .firstOrNull()
                .orEmpty()
        }.ifBlank {
            subtitleRuns.extractArtistRefs().joinToString(", ") { it.name }.ifBlank {
                subtitleRuns.nonSeparatorTexts()
                    .filterNot { it in nonArtistLabels || yearRegex.matches(it) }
                    .firstOrNull()
                    .orEmpty()
            }
        }
        val year = subtitleRuns?.mapNotNull { (it as? JsonObject)?.str("text") }
            ?.firstOrNull { yearRegex.matches(it.trim()) }
        val description = header?.obj("description")?.obj("musicDescriptionShelfRenderer")
            ?.obj("description")?.runsText()
        val thumbnails = parseThumbnails(
            header?.obj("thumbnail")?.obj("croppedSquareThumbnailRenderer")?.obj("thumbnail")
                ?: header?.obj("thumbnail")?.obj("musicThumbnailRenderer")?.obj("thumbnail")
        )
        val audioPlaylistId = extractAlbumPlaylistId(header, root)

        val tracks = mutableListOf<YtMusicTrackItem>()
        val contents = root
            .obj("contents")
            ?.obj("twoColumnBrowseResultsRenderer")
            ?.obj("secondaryContents")
            ?.obj("sectionListRenderer")
            ?.arr("contents")
            ?: findSectionListRenderer(root)?.arr("contents")

        contents?.forEach { entry ->
            val shelf = (entry as? JsonObject)?.obj("musicShelfRenderer") ?: return@forEach
            shelf.arr("contents")?.forEach { sub ->
                val renderer = (sub as? JsonObject)?.obj("musicResponsiveListItemRenderer") ?: return@forEach
                val parsed = parseResponsiveListItem(
                    renderer = renderer,
                    fallbackAlbum = YtMusicAlbumRef(title, browseId),
                    fallbackArtist = artist.takeIf { it.isNotBlank() }?.let { listOf(YtMusicArtistRef(it)) },
                    fallbackThumbnails = thumbnails
                )
                if (parsed is YtMusicShelfItem.Track) {
                    tracks.add(parsed.track)
                }
            }
        }

        return YtMusicAlbumPage(
            browseId = browseId,
            title = title,
            artist = artist,
            releaseYear = year,
            description = description,
            thumbnails = thumbnails,
            tracks = tracks,
            audioPlaylistId = audioPlaylistId
        )
    }

    fun parsePlaylistResponse(root: JsonObject, playlistId: String): YtMusicPlaylistPage {
        val header = extractResponsiveOrDetailHeader(root)
        val title = header?.obj("title")?.runsText().orEmpty().ifBlank { "Playlist" }
        val author = header?.obj("subtitle")?.runsText()
            ?.split("•")
            ?.map { it.trim() }
            ?.firstOrNull { it.isNotBlank() && !it.equals("Playlist", ignoreCase = true) }
        val trackCountText = header?.obj("secondSubtitle")?.runsText()
        val description = header?.obj("description")?.obj("musicDescriptionShelfRenderer")
            ?.obj("description")?.runsText()
        val thumbnails = parseThumbnails(
            header?.obj("thumbnail")?.obj("croppedSquareThumbnailRenderer")?.obj("thumbnail")
                ?: header?.obj("thumbnail")?.obj("musicThumbnailRenderer")?.obj("thumbnail")
        )

        val tracks = mutableListOf<YtMusicTrackItem>()
        var continuation: String? = null

        val secondaryShelf = root
            .obj("contents")
            ?.obj("twoColumnBrowseResultsRenderer")
            ?.obj("secondaryContents")
            ?.obj("sectionListRenderer")
            ?.arr("contents")
            ?.firstOrNull()
            ?.let { (it as? JsonObject)?.obj("musicPlaylistShelfRenderer") ?: (it as? JsonObject)?.obj("musicShelfRenderer") }

        val continuationShelf = root
            .obj("continuationContents")
            ?.obj("musicPlaylistShelfContinuation")
            ?: root.obj("continuationContents")?.obj("musicShelfContinuation")

        val primaryShelf = findSectionListRenderer(root)
            ?.arr("contents")
            ?.firstNotNullOfOrNull { entry ->
                val o = entry as? JsonObject ?: return@firstNotNullOfOrNull null
                o.obj("musicPlaylistShelfRenderer") ?: o.obj("musicShelfRenderer")
            }

        val receivedItems = root.arr("onResponseReceivedActions")
            ?.firstOrNull()
            ?.let { (it as? JsonObject)?.obj("appendContinuationItemsAction")?.arr("continuationItems") }

        val shelf = continuationShelf ?: secondaryShelf ?: primaryShelf
        val trackArray = shelf?.arr("contents") ?: receivedItems
        trackArray?.forEach { sub ->
            val subObj = sub as? JsonObject ?: return@forEach
            subObj.obj("musicResponsiveListItemRenderer")?.let { renderer ->
                val parsed = parseResponsiveListItem(renderer)
                if (parsed is YtMusicShelfItem.Track) {
                    tracks.add(parsed.track)
                }
            }
            subObj.obj("musicMultiRowListItemRenderer")?.let { renderer ->
                parseMultiRowPodcastEpisode(renderer, fallbackAuthor = author)?.let { tracks.add(it) }
            }
        }
        continuation = extractContinuationToken(shelf)
            ?: extractContinuationFromArray(receivedItems)
            ?: extractContinuationToken(findSectionListRenderer(root))

        return YtMusicPlaylistPage(
            playlistId = playlistId,
            title = title,
            author = author,
            description = description,
            trackCountText = trackCountText,
            thumbnails = thumbnails,
            tracks = tracks,
            continuation = continuation
        )
    }

    private fun parseMultiRowPodcastEpisode(
        renderer: JsonObject,
        fallbackAuthor: String?
    ): YtMusicTrackItem? {
        val title = renderer.obj("title")?.runsText()?.takeIf { it.isNotBlank() } ?: return null
        val watchEndpoint = renderer.obj("onTap")?.obj("watchEndpoint")
            ?: renderer.obj("overlay")
                ?.obj("musicItemThumbnailOverlayRenderer")
                ?.obj("content")
                ?.obj("musicPlayButtonRenderer")
                ?.obj("playNavigationEndpoint")
                ?.obj("watchEndpoint")
        val videoId = watchEndpoint?.str("videoId")?.takeIf { it.isNotBlank() } ?: return null
        val thumbnails = parseThumbnails(
            renderer.obj("thumbnail")?.obj("musicThumbnailRenderer")?.obj("thumbnail")
        )
        val subtitleText = renderer.obj("subtitle")?.runsText()?.trim().orEmpty()
        val durationRegex = Regex("^\\d{1,2}:\\d{2}(?::\\d{2})?$")
        val subtitleParts = subtitleText.split("•").map { it.trim() }.filter { it.isNotBlank() }
        val durationText = subtitleParts.lastOrNull { durationRegex.matches(it) }
        val artists = fallbackAuthor?.takeIf { it.isNotBlank() }
            ?.let { listOf(YtMusicArtistRef(it)) }
            ?: emptyList()
        val musicVideoType = watchEndpoint
            .obj("watchEndpointMusicSupportedConfigs")
            ?.obj("watchEndpointMusicConfig")
            ?.str("musicVideoType")
        return YtMusicTrackItem(
            videoId = videoId,
            title = title,
            artists = artists,
            album = subtitleText.takeIf { it.isNotBlank() }?.let { YtMusicAlbumRef(it) },
            durationText = durationText,
            durationMs = parseDurationMs(durationText),
            thumbnails = thumbnails,
            musicVideoType = musicVideoType,
            isVideo = false
        )
    }

    fun parseLibraryPlaylists(root: JsonObject): List<YtMusicPlaylistItem> =
        parseLibraryPlaylistsPage(root).first

    fun parseLibraryPlaylistsPage(root: JsonObject): Pair<List<YtMusicPlaylistItem>, String?> {
        val playlists = mutableListOf<YtMusicPlaylistItem>()
        var continuation: String? = null
        val contContents = root.obj("continuationContents")
        val gridCont = contContents?.obj("gridContinuation")
        val shelfCont = contContents?.obj("musicShelfContinuation")
        val receivedItems = root.arr("onResponseReceivedActions")
            ?.firstOrNull()
            ?.let { (it as? JsonObject)?.obj("appendContinuationItemsAction")?.arr("continuationItems") }

        fun parseItem(el: JsonObject) {
            el.obj("musicTwoRowItemRenderer")?.let { twoRow ->
                (parseTwoRowItem(twoRow) as? YtMusicShelfItem.Playlist)?.let { playlists.add(it.playlist) }
            }
            el.obj("musicResponsiveListItemRenderer")?.let { resp ->
                (parseResponsiveListItem(resp) as? YtMusicShelfItem.Playlist)?.let { playlists.add(it.playlist) }
            }
        }

        if (gridCont != null || shelfCont != null || receivedItems != null) {
            gridCont?.arr("items")?.forEach { (it as? JsonObject)?.let(::parseItem) }
            shelfCont?.arr("contents")?.forEach { (it as? JsonObject)?.let(::parseItem) }
            receivedItems?.forEach { (it as? JsonObject)?.let(::parseItem) }
            continuation = extractContinuationToken(gridCont)
                ?: extractContinuationToken(shelfCont)
                ?: extractContinuationFromArray(receivedItems)
        } else {
            val sectionList = findSectionListRenderer(root)
            sectionList?.arr("contents")?.forEach { section ->
                val secObj = section as? JsonObject ?: return@forEach
                secObj.obj("gridRenderer")?.let { grid ->
                    grid.arr("items")?.forEach { (it as? JsonObject)?.let(::parseItem) }
                    if (continuation == null) continuation = extractContinuationToken(grid)
                }
                secObj.obj("musicShelfRenderer")?.let { shelf ->
                    shelf.arr("contents")?.forEach { (it as? JsonObject)?.let(::parseItem) }
                    if (continuation == null) continuation = extractContinuationToken(shelf)
                }
            }
            if (continuation == null) continuation = extractContinuationToken(sectionList)
        }
        return playlists.distinctBy { it.playlistId } to continuation
    }

    fun parseLibraryAlbums(root: JsonObject): List<YtMusicAlbumItem> =
        parseLibraryAlbumsPage(root).first

    fun parseLibraryAlbumsPage(root: JsonObject): Pair<List<YtMusicAlbumItem>, String?> {
        val albums = mutableListOf<YtMusicAlbumItem>()
        var continuation: String? = null
        val contContents = root.obj("continuationContents")
        val gridCont = contContents?.obj("gridContinuation")
        val shelfCont = contContents?.obj("musicShelfContinuation")
        val receivedItems = root.arr("onResponseReceivedActions")
            ?.firstOrNull()
            ?.let { (it as? JsonObject)?.obj("appendContinuationItemsAction")?.arr("continuationItems") }

        fun parseItem(el: JsonObject) {
            el.obj("musicTwoRowItemRenderer")?.let { twoRow ->
                (parseTwoRowItem(twoRow) as? YtMusicShelfItem.Album)?.let { albums.add(it.album) }
            }
            el.obj("musicResponsiveListItemRenderer")?.let { resp ->
                (parseResponsiveListItem(resp) as? YtMusicShelfItem.Album)?.let { albums.add(it.album) }
            }
        }

        if (gridCont != null || shelfCont != null || receivedItems != null) {
            gridCont?.arr("items")?.forEach { (it as? JsonObject)?.let(::parseItem) }
            shelfCont?.arr("contents")?.forEach { (it as? JsonObject)?.let(::parseItem) }
            receivedItems?.forEach { (it as? JsonObject)?.let(::parseItem) }
            continuation = extractContinuationToken(gridCont)
                ?: extractContinuationToken(shelfCont)
                ?: extractContinuationFromArray(receivedItems)
        } else {
            val sectionList = findSectionListRenderer(root)
            sectionList?.arr("contents")?.forEach { section ->
                val secObj = section as? JsonObject ?: return@forEach
                secObj.obj("gridRenderer")?.let { grid ->
                    grid.arr("items")?.forEach { (it as? JsonObject)?.let(::parseItem) }
                    if (continuation == null) continuation = extractContinuationToken(grid)
                }
                secObj.obj("musicShelfRenderer")?.let { shelf ->
                    shelf.arr("contents")?.forEach { (it as? JsonObject)?.let(::parseItem) }
                    if (continuation == null) continuation = extractContinuationToken(shelf)
                }
            }
            if (continuation == null) continuation = extractContinuationToken(sectionList)
        }
        return albums.distinctBy { it.browseId } to continuation
    }

    fun parseLibraryArtists(root: JsonObject): List<YtMusicArtistItem> =
        parseLibraryArtistsPage(root).first

    fun parseLibraryArtistsPage(root: JsonObject): Pair<List<YtMusicArtistItem>, String?> {
        val artists = mutableListOf<YtMusicArtistItem>()
        var continuation: String? = null
        val contContents = root.obj("continuationContents")
        val gridCont = contContents?.obj("gridContinuation")
        val shelfCont = contContents?.obj("musicShelfContinuation")
        val receivedItems = root.arr("onResponseReceivedActions")
            ?.firstOrNull()
            ?.let { (it as? JsonObject)?.obj("appendContinuationItemsAction")?.arr("continuationItems") }

        fun parseItem(el: JsonObject) {
            el.obj("musicResponsiveListItemRenderer")?.let { resp ->
                (parseResponsiveListItem(resp) as? YtMusicShelfItem.Artist)?.let { artists.add(it.artist) }
            }
            el.obj("musicTwoRowItemRenderer")?.let { twoRow ->
                (parseTwoRowItem(twoRow) as? YtMusicShelfItem.Artist)?.let { artists.add(it.artist) }
            }
        }

        if (gridCont != null || shelfCont != null || receivedItems != null) {
            shelfCont?.arr("contents")?.forEach { (it as? JsonObject)?.let(::parseItem) }
            gridCont?.arr("items")?.forEach { (it as? JsonObject)?.let(::parseItem) }
            receivedItems?.forEach { (it as? JsonObject)?.let(::parseItem) }
            continuation = extractContinuationToken(shelfCont)
                ?: extractContinuationToken(gridCont)
                ?: extractContinuationFromArray(receivedItems)
        } else {
            val sectionList = findSectionListRenderer(root)
            sectionList?.arr("contents")?.forEach { section ->
                val secObj = section as? JsonObject ?: return@forEach
                secObj.obj("musicShelfRenderer")?.let { shelf ->
                    shelf.arr("contents")?.forEach { (it as? JsonObject)?.let(::parseItem) }
                    if (continuation == null) continuation = extractContinuationToken(shelf)
                }
                secObj.obj("gridRenderer")?.let { grid ->
                    grid.arr("items")?.forEach { (it as? JsonObject)?.let(::parseItem) }
                    if (continuation == null) continuation = extractContinuationToken(grid)
                }
            }
            if (continuation == null) continuation = extractContinuationToken(sectionList)
        }
        return artists.distinctBy { it.browseId } to continuation
    }

    fun parsePlayerStream(root: JsonObject, videoId: String): Result<YtMusicStreamInfo> {
        val playability = root.obj("playabilityStatus")
        val status = playability?.str("status").orEmpty()
        if (status.isNotBlank() && !status.equals("OK", ignoreCase = true)) {
            val reason = playability?.str("reason")
                ?: "This track is currently unplayable ($status)."
            return Result.failure(YtMusicException.Unplayable(reason))
        }

        val streamingData = root.obj("streamingData")
            ?: return Result.failure(YtMusicException.Unplayable("No streaming data returned for $videoId."))

        val allFormats = buildList {
            streamingData.arr("adaptiveFormats")?.forEach { (it as? JsonObject)?.let(::add) }
            streamingData.arr("formats")?.forEach { (it as? JsonObject)?.let(::add) }
        }

        val audioFormats = allFormats
            .filter { fmt ->
                val mime = fmt.str("mimeType").orEmpty()
                val url = fmt.str("url")
                mime.startsWith("audio/", ignoreCase = true) && !url.isNullOrBlank()
            }
            .sortedWith(
                compareByDescending<JsonObject> {
                    it.str("mimeType")?.contains("audio/mp4", ignoreCase = true) == true
                }.thenByDescending { it.int("bitrate") ?: 0 }
            )

        val chosen = audioFormats.firstOrNull()
            ?: return Result.failure(
                YtMusicException.Unplayable(
                    "No direct audio stream URL available (track may require cipher decryption or account cookies)."
                )
            )

        val streamUrl = chosen.str("url").orEmpty()
        val mimeType = chosen.str("mimeType")?.substringBefore(';').orEmpty().ifBlank { "audio/mp4" }
        val bitrate = chosen.int("bitrate") ?: 0
        val contentLength = chosen.str("contentLength")?.toLongOrNull()
        val durationMs = chosen.str("approxDurationMs")?.toLongOrNull()
            ?: root.obj("videoDetails")?.str("lengthSeconds")?.toLongOrNull()?.times(1000L)
            ?: 0L

        val expireMatcher = expireQueryRegex.matcher(streamUrl)
        val expiresAtMs = if (expireMatcher.find()) {
            expireMatcher.group(1)?.toLongOrNull()?.times(1000L) ?: (System.currentTimeMillis() + 3_600_000L)
        } else {
            val expiresInSec = streamingData.str("expiresInSeconds")?.toLongOrNull() ?: 3600L
            System.currentTimeMillis() + expiresInSec * 1000L
        }

        return Result.success(
            YtMusicStreamInfo(
                videoId = videoId,
                url = streamUrl,
                mimeType = mimeType,
                bitrate = bitrate,
                contentLength = contentLength,
                expiresAtMs = expiresAtMs,
                durationMs = durationMs
            )
        )
    }

    fun parseUpNexts(root: JsonObject): List<YtMusicTrackItem> {
        val tracks = mutableListOf<YtMusicTrackItem>()
        val panelContents = root
            .obj("contents")
            ?.obj("singleColumnMusicWatchNextResultsRenderer")
            ?.obj("tabbedRenderer")
            ?.obj("watchNextTabbedResultsRenderer")
            ?.arr("tabs")
            ?.firstOrNull()
            ?.let { it as? JsonObject }
            ?.obj("tabRenderer")
            ?.obj("content")
            ?.obj("musicQueueRenderer")
            ?.obj("content")
            ?.obj("playlistPanelRenderer")
            ?.arr("contents")

        panelContents?.forEach { item ->
            val renderer = (item as? JsonObject)?.obj("playlistPanelVideoRenderer") ?: return@forEach
            val videoId = renderer.str("videoId") ?: return@forEach
            val title = renderer.obj("title")?.runsText() ?: return@forEach
            val bylineRuns = renderer.obj("longBylineText")?.arr("runs")
                ?: renderer.obj("shortBylineText")?.arr("runs")
            val artists = mutableListOf<YtMusicArtistRef>()
            var album: YtMusicAlbumRef? = null
            bylineRuns?.forEach { run ->
                val runObj = run as? JsonObject ?: return@forEach
                val text = runObj.str("text").orEmpty()
                if (text.isBlank() || text == " • ") return@forEach
                val browseId = runObj.obj("navigationEndpoint")?.obj("browseEndpoint")?.str("browseId")
                when {
                    browseId?.startsWith("UC") == true -> artists.add(YtMusicArtistRef(text, browseId))
                    browseId?.startsWith("MPREb_") == true -> album = YtMusicAlbumRef(text, browseId)
                    artists.isEmpty() -> artists.add(YtMusicArtistRef(text, browseId))
                }
            }
            val durationText = renderer.obj("lengthText")?.runsText()
            val thumbnails = parseThumbnails(renderer.obj("thumbnail"))
            val playlistSetVideoId = renderer.str("playlistSetVideoId")
            tracks.add(
                YtMusicTrackItem(
                    videoId = videoId,
                    title = title,
                    artists = artists,
                    album = album,
                    durationText = durationText,
                    durationMs = parseDurationMs(durationText),
                    thumbnails = thumbnails,
                    playlistSetVideoId = playlistSetVideoId
                )
            )
        }
        return tracks
    }

    fun parseDurationMs(text: String?): Long {
        if (text.isNullOrBlank()) return 0L
        val parts = text.trim().split(':').mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60 + parts[1]) * 1000L
            3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]) * 1000L
            else -> 0L
        }
    }

    private fun parseCarouselShelf(shelf: JsonObject): YtMusicHomeShelf? {
        val title = shelf.obj("header")
            ?.obj("musicCarouselShelfBasicHeaderRenderer")
            ?.obj("title")
            ?.runsText()
            ?: shelf.obj("header")?.obj("musicShelfBasicHeaderRenderer")?.obj("title")?.runsText()
            ?: return null
        val items = shelf.arr("contents")?.mapNotNull { entry ->
            val obj = entry as? JsonObject ?: return@mapNotNull null
            obj.obj("musicTwoRowItemRenderer")?.let { parseTwoRowItem(it) }
                ?: obj.obj("musicResponsiveListItemRenderer")?.let { parseResponsiveListItem(it) }
        }.orEmpty()
        if (items.isEmpty()) return null
        return YtMusicHomeShelf(
            title = title,
            items = items,
            continuation = extractContinuationToken(shelf)
        )
    }

    private fun parseMusicShelf(shelf: JsonObject): YtMusicHomeShelf? {
        val title = shelf.obj("title")?.runsText() ?: "More"
        val items = shelf.arr("contents")?.mapNotNull { entry ->
            val renderer = (entry as? JsonObject)?.obj("musicResponsiveListItemRenderer") ?: return@mapNotNull null
            parseResponsiveListItem(renderer)
        }.orEmpty()
        if (items.isEmpty()) return null
        return YtMusicHomeShelf(
            title = title,
            items = items,
            continuation = extractContinuationToken(shelf)
        )
    }

    private fun parseCardShelfTopResult(card: JsonObject): YtMusicShelfItem? {
        val title = card.obj("title")?.runsText() ?: return null
        val nav = card.obj("title")?.arr("runs")?.firstOrNull()
            ?.let { (it as? JsonObject)?.obj("navigationEndpoint") }
            ?: card.obj("onTap")
        val thumbnails = parseThumbnails(
            card.obj("thumbnail")?.obj("musicThumbnailRenderer")?.obj("thumbnail")
        )
        val subtitle = card.obj("subtitle")?.runsText().orEmpty()
        val videoId = nav?.obj("watchEndpoint")?.str("videoId")
        val browseId = nav?.obj("browseEndpoint")?.str("browseId")

        return when {
            !videoId.isNullOrBlank() -> YtMusicShelfItem.Track(
                YtMusicTrackItem(
                    videoId = videoId,
                    title = title,
                    artists = subtitle.split("•").map { it.trim() }
                        .filter { it.isNotBlank() && !it.equals("Song", true) && !it.equals("Video", true) }
                        .take(1)
                        .map { YtMusicArtistRef(it) },
                    thumbnails = thumbnails
                )
            )
            browseId?.startsWith("UC") == true -> YtMusicShelfItem.Artist(
                YtMusicArtistItem(browseId = browseId, name = title, thumbnails = thumbnails)
            )
            browseId?.startsWith("MPREb_") == true -> YtMusicShelfItem.Album(
                YtMusicAlbumItem(browseId = browseId, title = title, thumbnails = thumbnails)
            )
            browseId?.startsWith("VL") == true || browseId?.startsWith("PL") == true -> YtMusicShelfItem.Playlist(
                YtMusicPlaylistItem(
                    playlistId = browseId.removePrefix("VL"),
                    browseId = browseId,
                    title = title,
                    thumbnails = thumbnails
                )
            )
            else -> null
        }
    }

    private fun parseTwoRowItem(renderer: JsonObject): YtMusicShelfItem? {
        val title = renderer.obj("title")?.runsText() ?: return null
        val thumbnails = parseThumbnails(
            renderer.obj("thumbnailRenderer")?.obj("musicThumbnailRenderer")?.obj("thumbnail")
        )
        val subtitleRuns = renderer.obj("subtitle")?.arr("runs")
        val nav = renderer.obj("navigationEndpoint")
        val watchEndpoint = nav?.obj("watchEndpoint")
        val browseEndpoint = nav?.obj("browseEndpoint")
        val browseId = browseEndpoint?.str("browseId")
        val pageType = browseEndpoint
            ?.obj("browseEndpointContextSupportedConfigs")
            ?.obj("browseEndpointContextMusicConfig")
            ?.str("pageType")

        if (watchEndpoint != null) {
            val videoId = watchEndpoint.str("videoId") ?: return null
            val artists = subtitleRuns.extractArtistRefs()
            return YtMusicShelfItem.Track(
                YtMusicTrackItem(
                    videoId = videoId,
                    title = title,
                    artists = artists,
                    thumbnails = thumbnails,
                    musicVideoType = watchEndpoint
                        .obj("watchEndpointMusicSupportedConfigs")
                        ?.obj("watchEndpointMusicConfig")
                        ?.str("musicVideoType")
                )
            )
        }

        if (browseId.isNullOrBlank()) return null

        return when {
            pageType == "MUSIC_PAGE_TYPE_ARTIST" || browseId.startsWith("UC") -> YtMusicShelfItem.Artist(
                YtMusicArtistItem(
                    browseId = browseId,
                    name = title,
                    subscriberCountText = renderer.obj("subtitle")?.runsText(),
                    thumbnails = thumbnails
                )
            )
            pageType == "MUSIC_PAGE_TYPE_ALBUM" || browseId.startsWith("MPREb_") -> {
                val texts = subtitleRuns.nonSeparatorTexts()
                val year = texts.firstOrNull { it.matches(Regex("^\\d{4}$")) }
                val type = texts.firstOrNull { it in setOf("Album", "Single", "EP") }
                YtMusicShelfItem.Album(
                    YtMusicAlbumItem(
                        browseId = browseId,
                        title = title,
                        artists = subtitleRuns.extractArtistRefs().ifEmpty {
                            texts.filterNot { it == year || it == type }.take(1).map { YtMusicArtistRef(it) }
                        },
                        year = year,
                        albumType = type,
                        thumbnails = thumbnails
                    )
                )
            }
            else -> {
                val texts = subtitleRuns.nonSeparatorTexts()
                YtMusicShelfItem.Playlist(
                    YtMusicPlaylistItem(
                        playlistId = browseId.removePrefix("VL"),
                        browseId = browseId,
                        title = title,
                        author = texts.firstOrNull(),
                        trackCountText = texts.lastOrNull()?.takeIf { it != texts.firstOrNull() },
                        thumbnails = thumbnails
                    )
                )
            }
        }
    }

    private fun parseResponsiveListItem(
        renderer: JsonObject,
        fallbackAlbum: YtMusicAlbumRef? = null,
        fallbackArtist: List<YtMusicArtistRef>? = null,
        fallbackThumbnails: List<YtMusicThumbnail> = emptyList()
    ): YtMusicShelfItem? {
        val flexColumns = renderer.arr("flexColumns") ?: return null
        val titleColumn = flexColumns.getOrNull(0)
            ?.let { (it as? JsonObject)?.obj("musicResponsiveListItemFlexColumnRenderer")?.obj("text") }
        val title = titleColumn?.runsText() ?: return null

        val subtitleColumn = flexColumns.getOrNull(1)
            ?.let { (it as? JsonObject)?.obj("musicResponsiveListItemFlexColumnRenderer")?.obj("text") }
        val subtitleRuns = subtitleColumn?.arr("runs")
        val thumbnails = parseThumbnails(
            renderer.obj("thumbnail")?.obj("musicThumbnailRenderer")?.obj("thumbnail")
        ).ifEmpty { fallbackThumbnails }

        val titleNav = titleColumn.arr("runs")?.firstOrNull()
            ?.let { (it as? JsonObject)?.obj("navigationEndpoint") }
        val itemNav = renderer.obj("navigationEndpoint")
        val overlayVideoId = renderer.obj("overlay")
            ?.obj("musicItemThumbnailOverlayRenderer")
            ?.obj("content")
            ?.obj("musicPlayButtonRenderer")
            ?.obj("playNavigationEndpoint")
            ?.obj("watchEndpoint")
            ?.str("videoId")
        val playlistItemDataVideoId = renderer.obj("playlistItemData")?.str("videoId")
        val playlistSetVideoId = renderer.obj("playlistItemData")?.str("playlistSetVideoId")

        val videoId = playlistItemDataVideoId
            ?: overlayVideoId
            ?: titleNav?.obj("watchEndpoint")?.str("videoId")
            ?: itemNav?.obj("watchEndpoint")?.str("videoId")

        val browseEndpoint = itemNav?.obj("browseEndpoint") ?: titleNav?.obj("browseEndpoint")
        val browseId = browseEndpoint?.str("browseId")
        val pageType = browseEndpoint
            ?.obj("browseEndpointContextSupportedConfigs")
            ?.obj("browseEndpointContextMusicConfig")
            ?.str("pageType")

        val fixedDuration = renderer.arr("fixedColumns")
            ?.firstOrNull()
            ?.let { (it as? JsonObject)?.obj("musicResponsiveListItemFixedColumnRenderer")?.obj("text")?.runsText() }
        val durationRegex = Regex("^\\d{1,2}:\\d{2}(?::\\d{2})?$")
        val durationText = fixedDuration?.takeIf { durationRegex.matches(it.trim()) }
            ?: subtitleRuns.nonSeparatorTexts().lastOrNull { durationRegex.matches(it.trim()) }

        if (!videoId.isNullOrBlank()) {
            val yearRegex = Regex("^\\d{4}$")
            val nonArtistLabels = setOf("Song", "Video", "Episode", "Album", "Single", "EP")
            val artists = subtitleRuns.extractArtistRefs()
                .ifEmpty {
                    val texts = subtitleRuns.nonSeparatorTexts()
                        .filterNot {
                            it == durationText ||
                                it in nonArtistLabels ||
                                yearRegex.matches(it) ||
                                it.endsWith("plays", ignoreCase = true) ||
                                it.endsWith("views", ignoreCase = true)
                        }
                    texts.take(1).map { YtMusicArtistRef(it) }
                }
                .ifEmpty { fallbackArtist.orEmpty() }

            var album = fallbackAlbum
            // Scan all flexColumns (in Liked Songs / Playlists, album is in flexColumns[2])
            renderer.arr("flexColumns")?.drop(1)?.forEach { colEl ->
                val colRuns = (colEl as? JsonObject)
                    ?.obj("musicResponsiveListItemFlexColumnRenderer")
                    ?.obj("text")
                    ?.arr("runs")
                colRuns?.forEach { run ->
                    val runObj = run as? JsonObject ?: return@forEach
                    val nav = runObj.obj("navigationEndpoint")?.obj("browseEndpoint")
                    val runBrowseId = nav?.str("browseId")
                    val runPageType = nav
                        ?.obj("browseEndpointContextSupportedConfigs")
                        ?.obj("browseEndpointContextMusicConfig")
                        ?.str("pageType")
                    if (runBrowseId?.startsWith("MPREb_") == true || runPageType == "MUSIC_PAGE_TYPE_ALBUM") {
                        val albumTitle = runObj.str("text").orEmpty().trim()
                        if (albumTitle.isNotBlank()) {
                            album = YtMusicAlbumRef(albumTitle, runBrowseId)
                        }
                    }
                }
            }

            val isPlayable = renderer.str("musicItemRendererDisplayPolicy") !=
                "MUSIC_ITEM_RENDERER_DISPLAY_POLICY_GREY_OUT"
            val isExplicit = renderer.arr("badges")?.any { badge ->
                val iconType = (badge as? JsonObject)
                    ?.obj("musicInlineBadgeRenderer")
                    ?.obj("icon")
                    ?.str("iconType")
                iconType == "MUSIC_EXPLICIT_BADGE"
            } == true

            val watchEndpoint = renderer.obj("overlay")
                ?.obj("musicItemThumbnailOverlayRenderer")
                ?.obj("content")
                ?.obj("musicPlayButtonRenderer")
                ?.obj("playNavigationEndpoint")
                ?.obj("watchEndpoint")
                ?: titleNav?.obj("watchEndpoint")
                ?: itemNav?.obj("watchEndpoint")
            val musicVideoType = watchEndpoint
                ?.obj("watchEndpointMusicSupportedConfigs")
                ?.obj("watchEndpointMusicConfig")
                ?.str("musicVideoType")

            val isVideo = musicVideoType == "MUSIC_VIDEO_TYPE_OMV" ||
                musicVideoType == "MUSIC_VIDEO_TYPE_UGC" ||
                subtitleRuns.nonSeparatorTexts().any { it.equals("Video", ignoreCase = true) }

            return YtMusicShelfItem.Track(
                YtMusicTrackItem(
                    videoId = videoId,
                    title = title,
                    artists = artists,
                    album = album,
                    durationText = durationText,
                    durationMs = parseDurationMs(durationText),
                    thumbnails = thumbnails,
                    playlistSetVideoId = playlistSetVideoId,
                    isExplicit = isExplicit,
                    isPlayable = isPlayable,
                    musicVideoType = musicVideoType,
                    isVideo = isVideo
                )
            )
        }

        if (browseId.isNullOrBlank()) return null

        return when {
            pageType == "MUSIC_PAGE_TYPE_ARTIST" || browseId.startsWith("UC") -> YtMusicShelfItem.Artist(
                YtMusicArtistItem(
                    browseId = browseId,
                    name = title,
                    subscriberCountText = subtitleColumn?.runsText(),
                    thumbnails = thumbnails
                )
            )
            pageType == "MUSIC_PAGE_TYPE_ALBUM" || browseId.startsWith("MPREb_") -> {
                val texts = subtitleRuns.nonSeparatorTexts()
                val year = texts.firstOrNull { it.matches(Regex("^\\d{4}$")) }
                val type = texts.firstOrNull { it in setOf("Album", "Single", "EP") }
                YtMusicShelfItem.Album(
                    YtMusicAlbumItem(
                        browseId = browseId,
                        title = title,
                        artists = subtitleRuns.extractArtistRefs().ifEmpty {
                            texts.filterNot { it == year || it == type }.take(1).map { YtMusicArtistRef(it) }
                        },
                        year = year,
                        albumType = type,
                        thumbnails = thumbnails
                    )
                )
            }
            else -> {
                val texts = subtitleRuns.nonSeparatorTexts()
                YtMusicShelfItem.Playlist(
                    YtMusicPlaylistItem(
                        playlistId = browseId.removePrefix("VL"),
                        browseId = browseId,
                        title = title,
                        author = texts.firstOrNull(),
                        trackCountText = texts.lastOrNull()?.takeIf { it != texts.firstOrNull() },
                        thumbnails = thumbnails
                    )
                )
            }
        }
    }

    private fun extractResponsiveOrDetailHeader(root: JsonObject): JsonObject? {
        return root.obj("header")?.obj("musicResponsiveHeaderRenderer")
            ?: root.obj("header")?.obj("musicDetailHeaderRenderer")
            ?: root.obj("contents")
                ?.obj("twoColumnBrowseResultsRenderer")
                ?.arr("tabs")
                ?.firstOrNull()
                ?.let { it as? JsonObject }
                ?.obj("tabRenderer")
                ?.obj("content")
                ?.obj("sectionListRenderer")
                ?.arr("contents")
                ?.firstOrNull()
                ?.let { (it as? JsonObject)?.obj("musicResponsiveHeaderRenderer") }
    }

    private fun findSectionListRenderer(root: JsonObject): JsonObject? {
        val contents = root.obj("contents") ?: return null
        val tabs = contents.obj("singleColumnBrowseResultsRenderer")?.arr("tabs")
            ?: contents.obj("tabbedSearchResultsRenderer")?.arr("tabs")
            ?: contents.obj("twoColumnBrowseResultsRenderer")?.arr("tabs")
        val firstTabContent = tabs
            ?.firstOrNull { tab ->
                val tabObj = (tab as? JsonObject)?.obj("tabRenderer")
                tabObj?.get("selected")?.jsonPrimitive?.contentOrNull != "false"
            }
            ?.let { (it as? JsonObject)?.obj("tabRenderer")?.obj("content") }
            ?: tabs?.firstOrNull()?.let { (it as? JsonObject)?.obj("tabRenderer")?.obj("content") }
        return firstTabContent?.obj("sectionListRenderer")
            ?: contents.obj("sectionListRenderer")
    }

    private fun extractAlbumPlaylistId(header: JsonObject?, root: JsonObject): String? {
        header?.arr("buttons")?.forEach { btnEl ->
            val btn = btnEl as? JsonObject ?: return@forEach
            val fromPlay = btn.obj("musicPlayButtonRenderer")
                ?.obj("playNavigationEndpoint")
                ?.obj("watchPlaylistEndpoint")
                ?.str("playlistId")
            if (!fromPlay.isNullOrBlank()) return fromPlay
            val fromToggle = btn.obj("toggleButtonRenderer")
                ?.obj("defaultServiceEndpoint")
                ?.obj("likeEndpoint")
                ?.obj("target")
                ?.str("playlistId")
            if (!fromToggle.isNullOrBlank()) return fromToggle
            val fromToggleToggled = btn.obj("toggleButtonRenderer")
                ?.obj("toggledServiceEndpoint")
                ?.obj("likeEndpoint")
                ?.obj("target")
                ?.str("playlistId")
            if (!fromToggleToggled.isNullOrBlank()) return fromToggleToggled
        }
        return root.obj("microformat")?.obj("microformatDataRenderer")?.str("urlCanonical")
            ?.substringAfter("list=", "")
            ?.substringBefore("&")
            ?.takeIf { it.isNotBlank() }
    }

    private fun extractContinuationToken(container: JsonObject?): String? {
        if (container == null) return null
        val fromContinuations = container.arr("continuations")
            ?.firstOrNull()
            ?.let { (it as? JsonObject)?.obj("nextContinuationData")?.str("continuation") }
        if (!fromContinuations.isNullOrBlank()) return fromContinuations
        return extractContinuationFromArray(container.arr("contents"))
            ?: extractContinuationFromArray(container.arr("items"))
            ?: extractContinuationFromArray(container.arr("continuationItems"))
    }

    private fun extractContinuationFromArray(array: JsonArray?): String? {
        if (array == null) return null
        for (i in array.lastIndex downTo 0) {
            val item = array[i] as? JsonObject ?: continue
            val token = item.obj("continuationItemRenderer")
                ?.obj("continuationEndpoint")
                ?.obj("continuationCommand")
                ?.str("token")
            if (!token.isNullOrBlank()) return token
        }
        return null
    }

    private fun parseThumbnails(thumbnailContainer: JsonObject?): List<YtMusicThumbnail> {
        return thumbnailContainer?.arr("thumbnails")?.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val url = obj.str("url")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val normalizedUrl = if (url.startsWith("//")) "https:$url" else url
            val upgradedUrl = upgradeThumbnailUrl(normalizedUrl)
            val width = obj.int("width") ?: 0
            val height = obj.int("height") ?: 0
            val boosted = upgradedUrl != normalizedUrl
            YtMusicThumbnail(
                url = upgradedUrl,
                width = if (boosted && width < 544) 544 else width,
                height = if (boosted && height < 544) 544 else height
            )
        }.orEmpty()
    }

    internal fun upgradeThumbnailUrl(url: String): String {
        if (url.contains("googleusercontent.com") || url.contains("ggpht.com")) {
            return url
                .replace(Regex("=w\\d+-h\\d+"), "=w544-h544")
                .replace(Regex("=s\\d+"), "=s544")
        }
        return url
    }

    private fun JsonArray?.runsText(): String =
        this?.mapNotNull { (it as? JsonObject)?.str("text") }?.joinToString("").orEmpty()

    private fun JsonObject.runsText(): String =
        this.str("simpleText") ?: this.arr("runs").runsText()

    private fun JsonArray?.nonSeparatorTexts(): List<String> =
        this?.mapNotNull { (it as? JsonObject)?.str("text")?.trim() }
            ?.filter { it.isNotBlank() && it != "•" && it != "," && it != "&" }
            .orEmpty()

    private fun JsonArray?.extractArtistRefs(): List<YtMusicArtistRef> {
        if (this == null) return emptyList()
        val refs = mutableListOf<YtMusicArtistRef>()
        this.forEach { el ->
            val obj = el as? JsonObject ?: return@forEach
            val text = obj.str("text")?.trim().orEmpty()
            val browseId = obj.obj("navigationEndpoint")?.obj("browseEndpoint")?.str("browseId")
            val pageType = obj.obj("navigationEndpoint")?.obj("browseEndpoint")
                ?.obj("browseEndpointContextSupportedConfigs")
                ?.obj("browseEndpointContextMusicConfig")
                ?.str("pageType")
            if (text.isNotBlank() && (pageType == "MUSIC_PAGE_TYPE_ARTIST" || browseId?.startsWith("UC") == true)) {
                refs.add(YtMusicArtistRef(text, browseId))
            }
        }
        return refs.distinctBy { it.name to it.browseId }
    }

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
    private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
    private fun JsonObject.int(key: String): Int? = this[key]?.jsonPrimitive?.intOrNull
    private fun JsonObject.long(key: String): Long? = this[key]?.jsonPrimitive?.longOrNull
}
