<script lang="ts">
	import { goto } from '$app/navigation';
	import PlayIcon from 'phosphor-svelte/lib/PlayIcon';
	import SkipForwardIcon from 'phosphor-svelte/lib/SkipForwardIcon';
	import StreamList from '$lib/components/StreamList.svelte';
	import FocusList from '$lib/components/FocusList.svelte';
	import { titleRailSeeAll } from '$lib/browse';
	import GenreLinks from '$lib/components/GenreLinks.svelte';
	import MediaRail from '$lib/components/MediaRail.svelte';
	import DownloadButton from '$lib/components/downloads/DownloadButton.svelte';
	import PlayButton from '$lib/components/title/PlayButton.svelte';
	import VideoPlayer from '$lib/components/VideoPlayer.svelte';
	import type { PlayerEpisode } from '$lib/components/player/EpisodesPanel.svelte';
	import TitleBackdrop from '$lib/components/title/TitleBackdrop.svelte';
	import ActionRow from '$lib/components/title/ActionRow.svelte';
	import { StreamPlayback } from '$lib/components/player/playback.svelte';
	import { together } from '$lib/components/together/together.svelte';
	import { activeProfile } from '@letsmoe/otter-app/profile';
	import { sidebarFocus } from '$lib/stores/focus';
	import { posterUrl, backdropUrl, formatRuntime } from '@letsmoe/otter-app/tmdb';
	import { detailPath, episodeLabel, type EpisodeRef, type RailItem } from '@letsmoe/otter-app/discovery';
	import {
		episodeCode,
		loadEpisodes,
		upNextEpisode,
		type SeasonEpisode
	} from '@letsmoe/otter-app/seriesDetail';
	import { loadTitleRails, type TitleRail } from '@letsmoe/otter-app/titleDetail';

	const STARRING_COUNT = 3;

	let { data } = $props();
	let s = $derived(data.title);
	let seasons = $derived(s?.seasons ?? []);
	let cast = $derived(s?.cast ?? []);
	let trailerKey = $derived(s?.trailerKey ?? null);
	let starring = $derived(cast.slice(0, STARRING_COUNT).map((member) => member.name));

	let backdrop = $derived(backdropUrl(s?.backdropPath) ?? posterUrl(s?.posterPath));

	const playback = new StreamPlayback();
	let playingEpisode = $state<SeasonEpisode | null>(null);
	let rails = $state<TitleRail[]>([]);
	let visibleRails = $derived(rails.filter((rail) => rail.items.length > 0));

	// All episodes load once on the client (progress needs the active profile).
	let allEpisodes = $state<SeasonEpisode[]>([]);
	let episodesLoading = $state(true);

	let activeSeasonNumber = $state<number | null>(null);
	let activeEpisodeId = $state<string | null>(null);

	let episodes = $derived(
		allEpisodes.filter((episode) => episode.seasonNumber === activeSeasonNumber)
	);
	let activeEpisode = $derived(allEpisodes.find((episode) => episode.id === activeEpisodeId));
	let playerEpisodes = $derived(allEpisodes.map(toPlayerEpisode));
	let upNext = $derived(linkedOrUpNext(allEpisodes));
	let nextEpisode = $derived(episodeAfter(playingEpisode));

	let trailerPlaying = $state(false);

	$effect(() => {
		const detail = s;
		rails = [];
		if (!detail) return;
		let cancelled = false;
		loadTitleRails(detail).then((loaded) => {
			if (!cancelled) rails = loaded;
		});
		return () => {
			cancelled = true;
		};
	});

	$effect(() => () => playback.stop());

	// The selected episode's links show below it; playing keeps following it.
	$effect(() => {
		if (!activeEpisodeId) return;
		playback.follow(activeEpisodeId);
	});

	// Watch Together: someone else started an episode of this show.
	$effect(() => {
		const pending = together.remoteMedia;
		if (!pending || episodesLoading) return;
		const episode = allEpisodes.find((candidate) => candidate.id === pending.mediaId);
		if (!episode || !together.takeRemoteMedia(episode.id)) return;
		selectEpisode(episode);
		playingEpisode = episode;
		playback.follow(episode.id);
		playback.playShared(pending.source);
	});

	// A deep link (Continue Watching) picks the episode; otherwise the profile's progress does.
	function linkedOrUpNext(episodes: SeasonEpisode[]) {
		const linked = episodes.find((episode) => episode.id === data.initialEpisodeId);
		if (linked) return { episode: linked, resume: linked.progress !== undefined };
		return upNextEpisode(episodes);
	}

	function episodeName(episode: SeasonEpisode): string {
		if (episode.name) return episode.name;
		return `Episode ${episode.episodeNumber}`;
	}

	function playerTitle(): string {
		if (!s || !playingEpisode) return '';
		return `${s.title} · ${episodeCode(playingEpisode)} ${episodeName(playingEpisode)}`;
	}

	function toPlayerEpisode(episode: SeasonEpisode): PlayerEpisode {
		return {
			id: episode.id,
			seasonNumber: episode.seasonNumber,
			episodeNumber: episode.episodeNumber,
			name: episode.name,
			overview: episode.overview,
			stillUrl: backdropUrl(episode.stillPath, 'w780'),
			progress: episode.progress
		};
	}

	function episodeAfter(episode: SeasonEpisode | null): SeasonEpisode | null {
		if (!episode?.next) return null;
		const nextId = episode.next.id;
		return allEpisodes.find((candidate) => candidate.id === nextId) || null;
	}

	function playEpisode(episode: SeasonEpisode) {
		selectEpisode(episode);
		playingEpisode = episode;
		playback.follow(episode.id);
		playback.play();
	}

	function playEpisodeById(episodeId: string) {
		const episode = allEpisodes.find((candidate) => candidate.id === episodeId);
		if (episode) playEpisode(episode);
	}

	// Without a following episode the player hides Next Ep.
	function nextEpisodeHandler(): (() => void) | undefined {
		const following = nextEpisode;
		if (!following) return undefined;
		return () => playEpisode(following);
	}

	// Play on the shown episode; before one is picked, the up-next one.
	function playShownEpisode() {
		const shown = activeEpisode || upNext?.episode;
		if (shown) playEpisode(shown);
	}

	function upNextLabel(): string {
		if (!upNext) return 'Play';
		const code = episodeCode(upNext.episode);
		if (upNext.resume) return `Resume ${code}`;
		return `Play ${code}`;
	}

	function playLabel(): string {
		if (!activeEpisode) return 'Play';
		const code = episodeCode(activeEpisode);
		if (activeEpisode.progress !== undefined && activeEpisode.progress < 0.9) return `Resume ${code}`;
		return `Play ${code}`;
	}

	function shareUrl(): string {
		if (!s) return '';
		return `https://www.themoviedb.org/tv/${s.id.split(':')[1]}`;
	}

	// Progress changed while watching; reload so Resume and the bars are current.
	async function closePlayer() {
		playback.close();
		playingEpisode = null;
		const profile = $activeProfile;
		if (!profile) return;
		allEpisodes = await loadEpisodes(data.id, profile.id);
	}

	function stillUrl(path: string | null): string | null {
		return backdropUrl(path, 'w780');
	}

	function seasonLabel(season: { seasonNumber: number; name: string | null }): string {
		if (season.name) return season.name;
		return `Season ${season.seasonNumber}`;
	}

	function seasonCountLabel(count: number): string {
		if (count === 1) return '1 season';
		return `${count} seasons`;
	}

	// Specials (season 0) are only the default when nothing else exists.
	function defaultSeasonNumber(): number | null {
		if (seasons.length === 0) return null;
		const regular = seasons.find((season) => season.seasonNumber > 0);
		if (regular) return regular.seasonNumber;
		return seasons[0].seasonNumber;
	}

	function firstEpisodeId(seasonNumber: number): string | null {
		const first = allEpisodes.find((episode) => episode.seasonNumber === seasonNumber);
		if (!first) return null;
		return first.id;
	}

	function selectSeason(seasonNumber: number) {
		activeSeasonNumber = seasonNumber;
		activeEpisodeId = firstEpisodeId(seasonNumber);
	}

	function selectEpisode(episode: EpisodeRef) {
		activeSeasonNumber = episode.seasonNumber;
		activeEpisodeId = episode.id;
	}

	// Initial selection: the deep-linked episode/season if valid, else the default season.
	function applyInitialSelection() {
		const linkedEpisode = allEpisodes.find((episode) => episode.id === data.initialEpisodeId);
		if (linkedEpisode) {
			selectEpisode(linkedEpisode);
			return;
		}
		const linkedSeason = seasons.find((season) => season.seasonNumber === data.initialSeasonNumber);
		if (linkedSeason) {
			selectSeason(linkedSeason.seasonNumber);
			return;
		}
		if (upNext) {
			selectEpisode(upNext.episode);
			return;
		}
		const fallback = defaultSeasonNumber();
		if (fallback !== null) selectSeason(fallback);
	}

	$effect(() => {
		const profile = $activeProfile;
		const seriesId = data.id;
		if (!profile) return;
		let cancelled = false;
		episodesLoading = true;
		loadEpisodes(seriesId, profile.id).then((loaded) => {
			if (cancelled) return;
			allEpisodes = loaded;
			episodesLoading = false;
			applyInitialSelection();
		});
		return () => {
			cancelled = true;
		};
	});

	// Vertical keyboard navigation between the page sections, same coordinator
	// pattern as the movie detail page. Left edge opens the sidebar.
	type SectionRef = { focus: () => void; focusFirst: () => void };
	let refs = $state<Record<string, SectionRef | undefined>>({});
	let lastSectionKey = 'seasons';

	function presentKeys(): string[] {
		const keys: string[] = [];
		if (seasons.length > 0) keys.push('seasons');
		if (episodes.length > 0) keys.push('episodes');
		if (activeEpisode) keys.push('sources');
		if (trailerKey) keys.push('trailer');
		if (cast.length > 0) keys.push('cast');
		for (const rail of visibleRails) keys.push(`rail:${rail.key}`);
		return keys;
	}

	function move(fromKey: string, direction: 'up' | 'down') {
		const keys = presentKeys();
		const index = keys.indexOf(fromKey);
		let targetIndex = index - 1;
		if (direction === 'down') targetIndex = index + 1;
		const targetKey = keys[targetIndex];
		if (!targetKey) return;
		lastSectionKey = targetKey;
		refs[targetKey]?.focusFirst();
	}

	function handleEdge(fromKey: string, direction: 'left' | 'right' | 'up' | 'down') {
		if (direction === 'left') {
			sidebarFocus.openSidebar();
			return;
		}
		if (direction === 'up' || direction === 'down') {
			move(fromKey, direction);
		}
	}

	// Initial focus lands on the season selector once seasons render.
	let initialFocusDone = false;
	$effect(() => {
		if (!s || initialFocusDone) return;
		const first = presentKeys()[0];
		if (!first) return;
		initialFocusDone = true;
		queueMicrotask(() => refs[first]?.focusFirst());
	});

	// Focus returns to the last section when the sidebar closes.
	let sidebarWasOpen = false;
	$effect(() => {
		const open = $sidebarFocus.open;
		if (sidebarWasOpen && !open) {
			queueMicrotask(() => refs[lastSectionKey]?.focus());
		}
		sidebarWasOpen = open;
	});

	function openActor(personId: string) {
		goto(`/persons/${personId}`);
	}

	function openRelated(item: RailItem) {
		goto(detailPath(item));
	}

	function episodeStreamTitle(seriesTitle: string, episode: SeasonEpisode): string {
		return `${seriesTitle} S${episode.seasonNumber}E${episode.episodeNumber}`;
	}
</script>

{#if playback.playerOpen && playingEpisode}
	<VideoPlayer
		src={playback.playing?.src || ''}
		mimeType={playback.playing?.mimeType || ''}
		title={playerTitle()}
		mediaId={playingEpisode.id}
		status={playback.status}
		loadError={playback.error}
		sources={playback.sourceOptions}
		currentSourceId={playback.playing?.sourceId}
		sharedSource={playback.playingSource}
		onsource={(sourceId) => playback.switchSource(sourceId)}
		onnext={nextEpisodeHandler()}
		episodes={playerEpisodes}
		onepisode={playEpisodeById}
		onclose={closePlayer}
	/>
{/if}


{#if !s}
	<div class="flex h-64 items-center justify-center">
		<span class="text-base-content/40">Series not found</span>
	</div>
{:else}
	<!-- Backdrop banner; the backdrop turns into the muted trailer. -->
	<div class="relative -m-6 mb-0 h-[85svh] min-h-96 overflow-hidden">
		<TitleBackdrop imageUrl={backdrop} {trailerKey} title={s.title} />
		<div class="from-base-100 absolute inset-0 bg-gradient-to-t via-transparent to-transparent"></div>
		<div class="from-base-100/70 absolute inset-0 bg-gradient-to-r to-transparent"></div>

		<div class="absolute right-10 bottom-8 left-10 flex flex-col gap-4 sm:flex-row sm:items-end">
			{#if posterUrl(s.posterPath)}
				<img
					src={posterUrl(s.posterPath)}
					alt={s.title}
					class="ring-base-100/10 hidden h-72 w-48 flex-shrink-0 rounded-xl object-cover shadow-2xl ring-1 sm:block"
				/>
			{/if}

			<div class="flex flex-1 flex-col gap-3">
				<h1 class="text-6xl font-bold leading-tight">{s.title}</h1>
				{#if s.tagline}
					<p class="text-base-content/50 text-sm italic">{s.tagline}</p>
				{/if}

				<div class="text-base-content/60 flex flex-wrap items-center gap-2 text-sm">
					{#if s.year}<span>{s.year}</span>{/if}
					{#if s.status}<span class="opacity-30">·</span><span class="capitalize">{s.status}</span>{/if}
					{#if seasons.length > 0}
						<span class="opacity-30">·</span>
						<span>{seasonCountLabel(seasons.length)}</span>
					{/if}
					{#if s.voteAverage > 0}
						<span class="opacity-30">·</span>
						<span>★ {s.voteAverage.toFixed(1)}</span>
					{/if}
				</div>

				<GenreLinks genres={s.genres} kind="series" />

				{#if s.overview}
					<p class="text-base-content/75 max-w-2xl text-sm leading-relaxed">{s.overview}</p>
				{/if}

				{#if starring.length > 0}
					<p class="text-base-content/50 text-sm">Starring: {starring.join(', ')}</p>
				{/if}

				<div class="flex flex-wrap items-center gap-4 pt-1">
					<PlayButton
						label={upNextLabel()}
						busy={episodesLoading}
						ready={!episodesLoading && upNext !== null}
						disabled={episodesLoading || upNext === null}
						onclick={() => upNext && playEpisode(upNext.episode)}
					/>
				</div>
				<ActionRow mediaId={s.id} title={s.title} shareUrl={shareUrl()} />
			</div>
		</div>
	</div>

	<!-- Season selector -->
	{#if seasons.length > 0}
		<div class="mt-10">
			<h2 class="mb-4 text-lg font-semibold">Seasons</h2>
			<FocusList
				bind:this={refs.seasons}
				items={seasons}
				orientation="horizontal"
				ariaLabel="Seasons"
				onselect={(season) => selectSeason(season.seasonNumber)}
				onedge={(dir) => handleEdge('seasons', dir)}
			>
				{#snippet item(season)}
					<div
						class="flex h-11 items-center rounded-lg px-5 text-sm font-semibold whitespace-nowrap {activeSeasonNumber ===
						season.seasonNumber
							? 'bg-white text-black'
							: 'bg-white/10 text-white'}"
					>
						{seasonLabel(season)}
					</div>
				{/snippet}
			</FocusList>
		</div>
	{/if}

	{#if episodesLoading && episodes.length === 0}
		<div class="mt-10 flex justify-center py-8">
			<span class="text-base-content/40 text-sm">Loading season…</span>
		</div>
	{/if}

	<!-- Episodes -->
	{#if episodes.length > 0}
		<div class="mt-12">
			<h2 class="mb-4 text-lg font-semibold">Episodes</h2>
			<FocusList
				bind:this={refs.episodes}
				items={episodes}
				orientation="horizontal"
				ariaLabel="Episodes"
				onselect={(episode) => playEpisode(episode)}
				onedge={(dir) => handleEdge('episodes', dir)}
			>
				{#snippet item(episode)}
					<div class="flex w-72 shrink-0 flex-col gap-2">
						<div
							class="tv-card aspect-video w-72 {activeEpisodeId === episode.id
								? 'ring-primary ring-2'
								: ''}"
						>
							{#if stillUrl(episode.stillPath)}
								<img
									src={stillUrl(episode.stillPath)}
									alt={episode.name ?? `Episode ${episode.episodeNumber}`}
									loading="lazy"
									class="h-full w-full object-cover"
								/>
							{:else}
								<div class="flex h-full w-full items-center justify-center">
									<span class="text-3xl opacity-20">🎬</span>
								</div>
							{/if}
							{#if episode.progress !== undefined}
								<div class="absolute inset-x-0 bottom-0 h-1 bg-black/50">
									<div class="bg-primary h-full" style="width: {episode.progress * 100}%"></div>
								</div>
							{/if}
						</div>
						<div class="flex flex-col">
							<span class="text-base-content/50 text-xs tabular-nums">Episode {episode.episodeNumber}</span>
							<span class="line-clamp-1 text-sm font-medium">
								{episode.name ?? `Episode ${episode.episodeNumber}`}
							</span>
						</div>
					</div>
				{/snippet}
			</FocusList>
		</div>
	{/if}

	<!-- Sources for the selected episode -->
	{#if activeEpisode}
		<div class="mt-12">
			<h2 class="mb-1 text-lg font-semibold">
				<PlayIcon size={18} weight="fill" class="mb-1 inline" />
				Episode {activeEpisode.episodeNumber}
				{#if activeEpisode.name}· {activeEpisode.name}{/if}
			</h2>
			<div class="text-base-content/60 mb-4 flex flex-wrap items-center gap-2 text-sm">
				{#if activeEpisode.airDate}<span>{activeEpisode.airDate}</span>{/if}
				{#if activeEpisode.airDate && formatRuntime(activeEpisode.runtime)}<span class="opacity-30">·</span>{/if}
				{#if formatRuntime(activeEpisode.runtime)}<span>{formatRuntime(activeEpisode.runtime)}</span>{/if}
			</div>
			{#if activeEpisode.overview}
				<p class="text-base-content/75 mb-4 max-w-2xl text-sm leading-relaxed">{activeEpisode.overview}</p>
			{/if}

			<StreamList
				bind:this={refs.sources}
				{playback}
				playLabel={playLabel()}
				onplay={playShownEpisode}
				onplaysource={(stream) => {
					playEpisode(activeEpisode);
					playback.playSource(stream);
				}}
				onedge={(dir) => handleEdge('sources', dir)}
			/>

			<div class="mt-4 flex flex-wrap items-center gap-3">
				<DownloadButton
					mediaId={activeEpisode.id}
					title={episodeStreamTitle(s.title, activeEpisode)}
				/>
				{#if activeEpisode.next}
					{@const upcoming = activeEpisode.next}
					<button
						type="button"
						onclick={() => selectEpisode(upcoming)}
						class="flex items-center gap-2 rounded-lg bg-white/10 px-4 py-2.5 text-sm font-semibold text-white transition-colors hover:bg-white/20"
					>
						<SkipForwardIcon size={16} weight="fill" />
						Next: {episodeLabel(upcoming)}
					</button>
				{/if}
			</div>
		</div>
	{/if}

	<!-- Trailer -->
	{#if trailerKey}
		<div class="mt-12">
			<h2 class="mb-4 text-lg font-semibold">Trailer</h2>
			{#if trailerPlaying}
				<div class="aspect-video max-w-3xl overflow-hidden rounded-xl bg-black">
					<iframe
						src={`https://www.youtube-nocookie.com/embed/${trailerKey}?autoplay=1`}
						title="{s.title} trailer"
						class="h-full w-full"
						allow="autoplay; encrypted-media; fullscreen"
						allowfullscreen
					></iframe>
				</div>
			{:else}
				<FocusList
					bind:this={refs.trailer}
					items={[trailerKey]}
					orientation="horizontal"
					ariaLabel="Trailer"
					onselect={() => (trailerPlaying = true)}
					onedge={(dir) => handleEdge('trailer', dir)}
				>
					{#snippet item(youtubeKey)}
						<div class="group relative aspect-video w-full max-w-3xl overflow-hidden rounded-xl bg-black">
							<img
								src={`https://img.youtube.com/vi/${youtubeKey}/hqdefault.jpg`}
								alt="{s.title} trailer"
								class="h-full w-full object-cover opacity-80 transition-opacity group-hover:opacity-100"
							/>
							<span
								class="absolute inset-0 m-auto flex h-16 w-16 items-center justify-center rounded-full bg-white/90 text-black shadow-xl"
							>
								<PlayIcon size={28} weight="fill" />
							</span>
						</div>
					{/snippet}
				</FocusList>
			{/if}
		</div>
	{/if}

	<!-- Cast -->
	{#if cast.length > 0}
		<div class="mt-12">
			<h2 class="mb-4 text-lg font-semibold">Cast</h2>
			<FocusList
				bind:this={refs.cast}
				items={cast}
				orientation="horizontal"
				ariaLabel="Cast"
				onselect={(member) => openActor(member.personId)}
				onedge={(dir) => handleEdge('cast', dir)}
			>
				{#snippet item(member)}
					<div class="flex w-28 shrink-0 flex-col gap-2">
						<div class="tv-card aspect-[2/3] w-28">
							{#if member.profileUrl}
								<img
									src={member.profileUrl}
									alt={member.name}
									loading="lazy"
									class="h-full w-full object-cover"
								/>
							{:else}
								<div class="flex h-full w-full items-center justify-center">
									<span class="text-3xl opacity-20">👤</span>
								</div>
							{/if}
						</div>
						<div class="flex flex-col">
							<span class="line-clamp-1 text-sm font-medium">{member.name}</span>
							{#if member.character}
								<span class="text-base-content/50 line-clamp-1 text-xs">{member.character}</span>
							{/if}
						</div>
					</div>
				{/snippet}
			</FocusList>
		</div>
	{/if}

	<!-- Related titles, grouped by lead actor and genre -->
	{#each visibleRails as rail (rail.key)}
		<div class="mt-12">
			<MediaRail
				bind:this={refs[`rail:${rail.key}`]}
				title={rail.title}
				items={rail.items}
				seeAll={titleRailSeeAll(rail.key, s.genres, 'series')}
				onselect={openRelated}
				onedge={(direction) => move(`rail:${rail.key}`, direction)}
			/>
		</div>
	{/each}

	<!-- Breathing room so focused (scaled) cards in the last rail aren't clipped. -->
	<div class="h-24"></div>
{/if}
