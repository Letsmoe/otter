package com.letsmoe.otter.tv.ui.title

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.letsmoe.otter.graphql.type.MediaType
import com.letsmoe.otter.tv.ui.components.CardRow
import com.letsmoe.otter.tv.ui.components.POSTER_ROW_SPACE
import com.letsmoe.otter.tv.ui.components.PosterPreviewCard
import com.letsmoe.otter.tv.ui.components.REGULAR_POSTER_WIDTH
import com.letsmoe.otter.tv.ui.components.FailedNotice
import com.letsmoe.otter.tv.ui.components.FullBleedBackdrop
import com.letsmoe.otter.tv.ui.components.HeroRowsPage
import com.letsmoe.otter.tv.ui.components.PageRow
import com.letsmoe.otter.tv.ui.home.ActorRow
import com.letsmoe.otter.tv.ui.home.AppTopBar
import com.letsmoe.otter.tv.ui.home.HomeTab
import com.letsmoe.otter.tv.ui.home.pageFocusEntry
import com.letsmoe.otter.ui.LoadState
import com.letsmoe.otter.ui.components.ActorItem
import com.letsmoe.otter.ui.media.RailItem
import com.letsmoe.otter.ui.title.CastMember
import com.letsmoe.otter.ui.title.LinkedEpisode
import com.letsmoe.otter.ui.title.UpNext
import com.letsmoe.otter.ui.title.PlayRequest
import com.letsmoe.otter.ui.title.RailsState
import com.letsmoe.otter.ui.title.SeriesViewModel
import com.letsmoe.otter.ui.title.TitleDetail
import com.letsmoe.otter.ui.title.TitleViewModel
import com.letsmoe.otter.ui.title.movieCreditLines
import com.letsmoe.otter.ui.title.movieFacts
import com.letsmoe.otter.ui.title.moviePlayLabel
import com.letsmoe.otter.ui.title.seriesCreditLines
import com.letsmoe.otter.ui.title.seriesFacts
import com.letsmoe.otter.ui.title.seriesPlayLabel
import com.letsmoe.otter.vpn.VpnStatusStore

// Under a movie's hero: the cast. Under a series' hero: the seasons and episodes.
private val MOVIE_FIRST_ROW_SPACE = POSTER_ROW_SPACE
private val SERIES_FIRST_ROW_SPACE = 196.dp

/** What a title page does with what's selected on it, and the home tab its top bar shows. */
class TitleNavigation(
    val onPlay: (PlayRequest) -> Unit,
    val onOpenItem: (RailItem) -> Unit,
    val onOpenPerson: (String) -> Unit,
    val onPlayVideo: (String) -> Unit,
    val onOpenScenes: (imageUrls: List<String>, index: Int) -> Unit,
    val homeTab: HomeTab,
    val onOpenHomeTab: (HomeTab) -> Unit,
)

/** A movie or series page, loaded from its id; a series opens on [linkedEpisode] when one is given. */
@Composable
fun TitleScreen(titleId: String, linkedEpisode: LinkedEpisode, navigation: TitleNavigation) {
    val viewModel = viewModel(key = "tv-title-$titleId") { TitleViewModel(titleId) }
    val detail by viewModel.detail.collectAsStateWithLifecycle()
    val page = remember { FocusRequester() }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.pageFocusEntry(page)) {
            when (val state = detail) {
                LoadState.Loading -> Unit
                is LoadState.Failed -> FailedNotice(
                    "Couldn't open this title",
                    state.message,
                    onRetry = viewModel::load,
                    modifier = Modifier.align(Alignment.Center),
                )
                is LoadState.Loaded -> LoadedTitle(state.value, viewModel, linkedEpisode, navigation)
            }
        }
        AppTopBar(navigation.homeTab, page, selectOnFocus = false, onSelectTab = navigation.onOpenHomeTab)
    }
}

private fun headerActions(viewModel: TitleViewModel, navigation: TitleNavigation): HeaderActions {
    return HeaderActions(
        onToggleMyList = viewModel::toggleWatchlist,
        onRate = viewModel::rate,
        onPlayTrailer = navigation.onPlayVideo,
    )
}

@Composable
private fun LoadedTitle(detail: TitleDetail, viewModel: TitleViewModel, linkedEpisode: LinkedEpisode, navigation: TitleNavigation) {
    if (detail.mediaType == MediaType.SERIES) {
        SeriesTitle(detail, viewModel, linkedEpisode, navigation)
        return
    }
    MovieTitle(detail, viewModel, navigation)
}

@Composable
private fun MovieTitle(detail: TitleDetail, viewModel: TitleViewModel, navigation: TitleNavigation) {
    val streams by viewModel.streams.collectAsStateWithLifecycle()
    val rails by viewModel.rails.collectAsStateWithLifecycle()
    val vpn by VpnStatusStore.status.collectAsStateWithLifecycle()
    val play = PlayAction(
        label = moviePlayLabel(streams, vpn.unblockLabel),
        enabled = !streams.nothingFound && !streams.vpnBlocked,
        onClick = { navigation.onPlay(PlayRequest(detail.id)) },
    )
    TitleLayout(detail, MOVIE_FIRST_ROW_SPACE, belowHeaderRows(detail, rails, navigation)) {
        TitleHeader(detail, movieFacts(detail), movieCreditLines(detail), play, headerActions(viewModel, navigation))
    }
}

@Composable
private fun SeriesTitle(detail: TitleDetail, viewModel: TitleViewModel, linkedEpisode: LinkedEpisode, navigation: TitleNavigation) {
    val seriesViewModel = viewModel(key = "tv-series-${detail.id}") { SeriesViewModel(detail.id, linkedEpisode) }
    val episodes by seriesViewModel.state.collectAsStateWithLifecycle()
    val rails by viewModel.rails.collectAsStateWithLifecycle()
    val vpn by VpnStatusStore.status.collectAsStateWithLifecycle()
    // Back from the player (same activity, no resume) or the app, Resume and the progress bars should be current.
    LaunchedEffect(Unit) { seriesViewModel.loadEpisodes() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { seriesViewModel.loadEpisodes() }
    val upNext = episodes.upNext
    val play = PlayAction(
        label = seriesPlayLabel(upNext, vpn.blocksStreaming, vpn.unblockLabel),
        enabled = upNext != null && !vpn.blocksStreaming,
        onClick = { playUpNext(upNext, navigation.onPlay) },
    )
    val episodesRow = PageRow("episodes") {
        EpisodesSection(detail, episodes, onSelectSeason = seriesViewModel::selectSeason, onPlay = navigation.onPlay)
    }
    val rows = listOf(episodesRow) + belowHeaderRows(detail, rails, navigation)
    TitleLayout(detail, SERIES_FIRST_ROW_SPACE, rows) {
        TitleHeader(detail, seriesFacts(detail), seriesCreditLines(detail), play, headerActions(viewModel, navigation))
    }
}

private fun playUpNext(upNext: UpNext?, onPlay: (PlayRequest) -> Unit) {
    if (upNext == null) {
        return
    }
    onPlay(PlayRequest(upNext.episode.id))
}

/** The hero with the title's details over its backdrop, then [rows]. */
@Composable
private fun TitleLayout(detail: TitleDetail, firstRowSpace: Dp, rows: List<PageRow>, header: @Composable () -> Unit) {
    HeroRowsPage(
        firstRowSpace = firstRowSpace,
        rows = rows,
        backdrop = { modifier -> FullBleedBackdrop(detail.bannerUrl, modifier) },
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
            header()
        }
    }
}

/** The cast, then the trailers and scenes, then "More like this" and the title's other rails. */
private fun belowHeaderRows(detail: TitleDetail, rails: RailsState, navigation: TitleNavigation): List<PageRow> {
    val rows = mutableListOf<PageRow>()
    val cast = detail.cast.map(::actorOf)
    if (cast.isNotEmpty()) {
        rows.add(PageRow("cast") { ActorRow("Cast", cast, navigation.onOpenPerson) })
    }
    if (detail.videos.isNotEmpty() || detail.sceneUrls.isNotEmpty()) {
        rows.add(PageRow("media") { TrailersAndScenesRow(detail.videos, detail.sceneUrls, navigation) })
    }
    for (rail in rails.rails) {
        if (rail.items.isEmpty()) {
            continue
        }
        rows.add(PageRow(rail.key) { RailRow(rail.title, rail.items, navigation.onOpenItem) })
    }
    return rows
}

/** Captioned cards that grow into a trailer preview with the title's details when focus rests on them. */
@Composable
private fun RailRow(title: String, items: List<RailItem>, onOpenItem: (RailItem) -> Unit) {
    CardRow(title) {
        items(items, key = { item -> item.id }) { item ->
            PosterPreviewCard(item, REGULAR_POSTER_WIDTH, onClick = { onOpenItem(item) })
        }
    }
}

private fun actorOf(member: CastMember): ActorItem {
    return ActorItem(member.personId, member.name, member.profileUrl, member.character)
}
