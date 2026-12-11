<script lang="ts">
	import { onMount } from 'svelte';
	import { goto } from '$app/navigation';
	import { page as routePage } from '$app/stores';
	import SegmentedBar from './SegmentedBar.svelte';
	import { browsePath } from '$lib/browse';
	import MediaCard from './MediaCard.svelte';
	import FocusGrid from './FocusGrid.svelte';
	import { sidebarFocus } from '$lib/stores/focus';
	import {
		fetchGenres,
		fetchLibraryPage,
		detailPath,
		LIBRARY_PAGE_SIZE,
		type RailItem,
		type MediaKind
	} from '@letsmoe/otter-app/discovery';

	interface Props {
		kind: MediaKind;
		title: string;
	}

	let { kind, title }: Props = $props();

	const GRID_CLASS = 'grid-cols-2 gap-4 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5';

	const ALL_GENRES_LABEL = 'All';
	const KIND_OPTIONS: { value: MediaKind; label: string }[] = [
		{ value: 'movie', label: 'Movies' },
		{ value: 'series', label: 'TV Shows' }
	];

	function genreFromUrl(url: URL): string {
		const value = url.searchParams.get('genre');
		if (!value) return '';
		return value;
	}

	let genres = $state<string[]>([]);
	// The chosen genre lives in the URL so a browse view can be linked and reloaded.
	let genre = $derived(genreFromUrl($routePage.url));

	let items = $state<RailItem[]>([]);
	let page = $state(0);
	// Start loading so first paint shows the spinner, not an empty-state flash.
	let loading = $state(true);
	let done = $state(false);
	let sentinel = $state<HTMLElement | null>(null);

	let chipBar = $state<HTMLElement | null>(null);
	let gridRef = $state<{ focus: () => void; focusFirst: () => void }>();

	onMount(() => {
		fetchGenres().then((loaded) => (genres = loaded));
	});

	// A genre change resets the grid to its first page.
	$effect(() => {
		loadFirstPage(genre);
	});

	let initialFocusDone = false;
	async function loadFirstPage(selectedGenre: string) {
		loading = true;
		page = 0;
		done = false;
		const first = await fetchLibraryPage(kind, selectedGenre, 0);
		items = first;
		done = first.length < LIBRARY_PAGE_SIZE;
		loading = false;
		// Land focus in the grid the first time results arrive.
		if (!initialFocusDone && first.length > 0) {
			initialFocusDone = true;
			queueMicrotask(() => gridRef?.focusFirst());
		}
	}

	async function loadMore() {
		if (loading || done) return;
		loading = true;
		const nextPage = page + 1;
		const rows = await fetchLibraryPage(kind, genre, nextPage);
		items = [...items, ...rows];
		page = nextPage;
		done = rows.length < LIBRARY_PAGE_SIZE;
		loading = false;
	}

	// Infinite scroll: load the next page when the sentinel scrolls into view.
	$effect(() => {
		if (!sentinel) return;
		const observer = new IntersectionObserver(
			(observed) => {
				if (observed[0]?.isIntersecting) loadMore();
			},
			{ rootMargin: '600px' }
		);
		observer.observe(sentinel);
		return () => observer.disconnect();
	});

	// Refocus the grid when the sidebar closes.
	let sidebarWasOpen = false;
	$effect(() => {
		const open = $sidebarFocus.open;
		if (sidebarWasOpen && !open) {
			queueMicrotask(() => gridRef?.focus());
		}
		sidebarWasOpen = open;
	});

	function heading(): string {
		if (!genre) return title;
		return `${title} · ${genre}`;
	}

	function chipClass(chipGenre: string): string {
		if (chipGenre === genre) return 'bg-base-content text-base-100';
		return 'bg-base-200 text-base-content/80 hover:bg-base-content/20';
	}

	function selectGenre(chipGenre: string) {
		goto(browsePath(kind, chipGenre), { replaceState: true, keepFocus: true });
	}

	function selectKind(chosen: MediaKind) {
		goto(browsePath(chosen, genre));
	}

	function focusChips() {
		chipBar?.querySelector('button')?.focus();
	}

	function onGridEdge(direction: 'left' | 'right' | 'up' | 'down') {
		if (direction === 'left') sidebarFocus.openSidebar();
		else if (direction === 'up') focusChips();
		else if (direction === 'down') loadMore();
	}
</script>

<div class="flex flex-col gap-6">
	<div class="flex flex-wrap items-center justify-between gap-4">
		<h1 class="text-3xl font-bold">{heading()}</h1>
		<SegmentedBar options={KIND_OPTIONS} selected={kind} onselect={selectKind} />
	</div>

	<div bind:this={chipBar} class="flex flex-wrap gap-2" role="group" aria-label="Genres">
		{#each ['', ...genres] as chipGenre (chipGenre)}
			<button
				type="button"
				aria-pressed={chipGenre === genre}
				class="rounded-full px-4 py-1.5 text-sm font-medium transition-colors outline-none focus-visible:ring-2 focus-visible:ring-white {chipClass(chipGenre)}"
				onclick={() => selectGenre(chipGenre)}
			>
				{chipGenre || ALL_GENRES_LABEL}
			</button>
		{/each}
	</div>

	{#if items.length === 0 && !loading}
		<div class="flex flex-col items-center gap-3 py-24 text-center">
			<span class="text-6xl opacity-10">🎬</span>
			<p class="text-base-content/40">Nothing here yet. Titles appear once they were searched, trending or recommended.</p>
		</div>
	{:else}
		<FocusGrid
			bind:this={gridRef}
			{items}
			ariaLabel={title}
			gridClass={GRID_CLASS}
			onselect={(item) => goto(detailPath(item))}
			onedge={onGridEdge}
			onnearend={loadMore}
		>
			{#snippet item(entry)}
				<!-- FocusGrid's cell handles click/Enter navigation. -->
				<MediaCard item={entry} onclick={() => {}} />
			{/snippet}
		</FocusGrid>
	{/if}

	{#if loading}
		<div class="flex justify-center py-8">
			<span class="text-base-content/40 text-sm">Loading…</span>
		</div>
	{/if}

	<!-- Infinite-scroll trigger; sits below the grid. -->
	<div bind:this={sentinel} class="h-1"></div>
</div>
