<script lang="ts">
	import { goto } from '$app/navigation';
	import MagnifyingGlassIcon from 'phosphor-svelte/lib/MagnifyingGlassIcon';
	import SpinnerGapIcon from 'phosphor-svelte/lib/SpinnerGapIcon';
	import XIcon from 'phosphor-svelte/lib/XIcon';
	import { searchTitles } from '@letsmoe/otter-app/search';
	import {
		detailPath,
		fetchRelated,
		fetchTrending,
		type MediaKind,
		type RailItem
	} from '@letsmoe/otter-app/discovery';
	import {
		LENGTH_FILTER,
		RATING_FILTER,
		SEASONS_FILTER,
		combineFilters,
		type FilterGroup
	} from '@letsmoe/otter-app/searchFilters';
	import GenreChips from '$lib/components/GenreChips.svelte';
	import ClockCounterClockwiseIcon from 'phosphor-svelte/lib/ClockCounterClockwiseIcon';
	import { fetchTopRated } from '@letsmoe/otter-app/catalog';
	import { forgetSearch, loadRecentSearches, rememberSearch } from '$lib/recentSearches';
	import MediaRail from '$lib/components/MediaRail.svelte';
	import SegmentedBar from '$lib/components/SegmentedBar.svelte';
	import FilterSelect from '$lib/components/FilterSelect.svelte';

	type SearchType = 'all' | MediaKind;

	const TYPE_OPTIONS: { value: SearchType; label: string }[] = [
		{ value: 'all', label: 'All' },
		{ value: 'movie', label: 'Movies' },
		{ value: 'series', label: 'TV Shows' }
	];

	const DEBOUNCE_MS = 300;

	let query = $state('');
	let searchType = $state<SearchType>('all');
	let chosenFilters = $state<Record<string, string>>({});
	let results = $state<RailItem[]>([]);
	let loading = $state(false);
	let trending = $state<RailItem[]>([]);
	let topRatedMovies = $state<RailItem[]>([]);
	let topRatedShows = $state<RailItem[]>([]);
	let recentSearches = $state<string[]>(loadRecentSearches());
	// "More Like X" rows for the best movie and the best show of the results.
	let relatedRows = $state<{ title: string; items: RailItem[] }[]>([]);

	let debounceTimer: ReturnType<typeof setTimeout> | null = null;
	let requestToken = 0;

	let inputEl = $state<HTMLInputElement>();

	let resultCount = $derived(results.length);

	let filterGroups = $derived(groupsFor(searchType));

	function groupsFor(type: SearchType): FilterGroup[] {
		if (type === 'movie') return [RATING_FILTER, LENGTH_FILTER];
		if (type === 'series') return [RATING_FILTER, SEASONS_FILTER];
		return [];
	}

	function chosenValue(group: FilterGroup): string {
		return chosenFilters[group.key] || group.options[0].value;
	}

	function searchKind(): MediaKind | undefined {
		if (searchType === 'all') return undefined;
		return searchType;
	}

	async function runSearch(text: string) {
		requestToken += 1;
		const token = requestToken;
		if (!text.trim()) {
			results = [];
			relatedRows = [];
			loading = false;
			return;
		}
		loading = true;
		const found = await searchTitles(text, {
			kind: searchKind(),
			filter: combineFilters(filterGroups, chosenFilters)
		});
		if (token !== requestToken) return;
		results = found;
		loading = false;
		loadRelatedRows(found, token);
	}

	async function loadRelatedRows(found: RailItem[], token: number) {
		relatedRows = [];
		const seeds: RailItem[] = [];
		const bestMovie = found.find((item) => item.mediaType === 'movie');
		const bestShow = found.find((item) => item.mediaType === 'series');
		if (bestMovie) seeds.push(bestMovie);
		if (bestShow) seeds.push(bestShow);
		const rows = await Promise.all(
			seeds.map(async (seed) => ({ title: `More like ${seed.title}`, items: await fetchRelated(seed.id) }))
		);
		if (token !== requestToken) return;
		relatedRows = rows.filter((row) => row.items.length > 0);
	}

	function selectType(type: SearchType) {
		searchType = type;
		chosenFilters = {};
		runSearch(query);
	}

	function selectFilter(group: FilterGroup, value: string) {
		chosenFilters = { ...chosenFilters, [group.key]: value };
		runSearch(query);
	}

	function openItem(item: RailItem) {
		recentSearches = rememberSearch(query);
		goto(detailPath(item));
	}

	function runRecentSearch(text: string) {
		query = text;
		runSearch(text);
		inputEl?.focus();
	}

	function removeRecentSearch(text: string) {
		recentSearches = forgetSearch(text);
	}

	function onSearchKeydown(event: KeyboardEvent) {
		if (event.key !== 'Enter') return;
		if (debounceTimer) clearTimeout(debounceTimer);
		recentSearches = rememberSearch(query);
		runSearch(query);
	}

	// Genre chips follow the type switch; "All" opens movies.
	function chipKind(): MediaKind {
		if (searchType === 'series') return 'series';
		return 'movie';
	}

	function scheduleSearch() {
		if (debounceTimer) clearTimeout(debounceTimer);
		debounceTimer = setTimeout(() => runSearch(query), 300);
	}

	function clearQuery() {
		query = '';
		scheduleSearch();
		inputEl?.focus();
	}

	function kindLabel(result: RailItem): string {
		if (result.mediaType === 'series') return 'Series';
		return 'Movie';
	}

	$effect(() => {
		fetchTrending().then((items) => (trending = items));
		fetchTopRated('movie').then((items) => (topRatedMovies = items));
		fetchTopRated('series').then((items) => (topRatedShows = items));
	});

	// Focus the field on entry so typing starts immediately.
	$effect(() => {
		queueMicrotask(() => inputEl?.focus());
	});
</script>

<div class="flex w-full flex-col gap-6">
	<h1 class="text-2xl font-bold tracking-tight">Search</h1>


	<!-- Search field -->
	<div
		class="border-base-300 bg-base-100 focus-within:border-base-content/30 flex items-center gap-3 rounded-md border px-3 py-2 transition-colors"
	>
		{#if loading}
			<SpinnerGapIcon size={20} class="text-primary shrink-0 animate-spin" />
		{:else}
			<MagnifyingGlassIcon size={20} class="text-base-content/40 shrink-0" />
		{/if}
		<input
			bind:this={inputEl}
			bind:value={query}
			oninput={scheduleSearch}
			onkeydown={onSearchKeydown}
			type="text"
			placeholder="Search movies & series…"
			class="placeholder:text-base-content/30 min-w-0 flex-1 bg-transparent text-base outline-none"
		/>
		{#if query}
			<button
				type="button"
				onclick={clearQuery}
				aria-label="Clear search"
				class="text-base-content/40 hover:text-base-content shrink-0 transition-colors"
			>
				<XIcon size={18} />
			</button>
		{/if}
	</div>

	<div class="flex flex-wrap items-center gap-2">
		<SegmentedBar options={TYPE_OPTIONS} selected={searchType} onselect={selectType} />
		{#each filterGroups as group (group.key)}
			<FilterSelect
				label={group.label}
				options={group.options}
				selected={chosenValue(group)}
				onselect={(value) => selectFilter(group, value)}
			/>
		{/each}
	</div>

	<!-- Results -->
	{#if !query.trim()}
		{#if recentSearches.length > 0}
			<section class="flex flex-col gap-3">
				<h2 class="text-base-content text-lg font-semibold">Recent searches</h2>
				<div class="flex flex-wrap gap-2">
					{#each recentSearches as recent (recent)}
						<span class="bg-base-200 flex items-center gap-1 rounded-full pr-1 pl-3 text-sm">
							<ClockCounterClockwiseIcon size={14} class="text-base-content/40" />
							<button type="button" class="py-1.5 pl-1" onclick={() => runRecentSearch(recent)}>
								{recent}
							</button>
							<button
								type="button"
								aria-label="Remove {recent}"
								class="text-base-content/40 hover:text-base-content rounded-full p-1.5"
								onclick={() => removeRecentSearch(recent)}
							>
								<XIcon size={12} />
							</button>
						</span>
					{/each}
				</div>
			</section>
		{/if}
		<section class="flex flex-col gap-3">
			<h2 class="text-base-content text-lg font-semibold">Browse by genre</h2>
			<GenreChips kind={chipKind()} />
		</section>
		<MediaRail title="Trending now" items={trending} onselect={openItem} />
		<MediaRail
			title="Top rated movies"
			items={topRatedMovies}
			seeAll={{ href: '/movies/all', label: 'All movies' }}
			onselect={openItem}
		/>
		<MediaRail
			title="Top rated shows"
			items={topRatedShows}
			seeAll={{ href: '/series/all', label: 'All TV shows' }}
			onselect={openItem}
		/>
	{:else if resultCount === 0 && !loading}
		<div class="text-base-content/40 flex flex-col items-center gap-3 py-24 text-center">
			<p>No results for "{query}".</p>
		</div>
	{:else}
		<div class="grid grid-cols-2 gap-4 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-6">
			{#each results as result (result.id)}
				<button
					type="button"
					onclick={() => openItem(result)}
					class="group flex flex-col gap-2 text-left"
				>
					<div class="bg-base-300 relative aspect-[2/3] w-full overflow-hidden rounded-xl">
						{#if result.posterUrl}
							<img
								src={result.posterUrl}
								alt={result.title}
								loading="lazy"
								class="h-full w-full object-cover transition-transform group-hover:scale-105"
							/>
						{:else}
							<div class="flex h-full w-full items-center justify-center">
								<span class="text-5xl opacity-10">🎬</span>
							</div>
						{/if}
						<span
							class="bg-base-100/80 text-base-content/70 absolute top-2 right-2 rounded-full px-2 py-0.5 text-[0.65rem] font-medium uppercase"
						>
							{kindLabel(result)}
						</span>
					</div>
					<div class="px-0.5">
						<p class="line-clamp-1 text-sm font-medium">{result.title}</p>
						{#if result.subtitle}
							<p class="text-base-content/40 text-xs">{result.subtitle}</p>
						{/if}
					</div>
				</button>
			{/each}
		</div>
		{#each relatedRows as row (row.title)}
			<MediaRail title={row.title} items={row.items} onselect={openItem} />
		{/each}
	{/if}
</div>
