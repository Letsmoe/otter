<script lang="ts">
	// My List: poster grid with a type switch (All, Movies, TV Shows), a sort
	// choice and a remove button on hover.
	import { get } from 'svelte/store';
	import { goto } from '$app/navigation';
	import XIcon from 'phosphor-svelte/lib/XIcon';
	import MediaCard from '$lib/components/MediaCard.svelte';
	import SegmentedBar from '$lib/components/SegmentedBar.svelte';
	import FilterSelect from '$lib/components/FilterSelect.svelte';
	import { activeProfile } from '@letsmoe/otter-app/profile';
	import {
		detailPath,
		fetchWatchlist,
		onlyKind,
		removeFromWatchlist,
		sortRailItems,
		type ListOrder,
		type MediaKind,
		type RailItem
	} from '@letsmoe/otter-app/discovery';

	type ListType = 'all' | MediaKind;

	const TYPE_OPTIONS: { value: ListType; label: string }[] = [
		{ value: 'all', label: 'All' },
		{ value: 'movie', label: 'Movies' },
		{ value: 'series', label: 'TV Shows' }
	];

	const ORDER_OPTIONS: { value: ListOrder; label: string }[] = [
		{ value: 'added', label: 'Recently Added' },
		{ value: 'title', label: 'A–Z' },
		{ value: 'release', label: 'Release Date' }
	];

	let items = $state<RailItem[]>([]);
	let loaded = $state(false);
	let listType = $state<ListType>('all');
	let order = $state<ListOrder>('added');

	let shownItems = $derived(sortRailItems(itemsOfType(items, listType), order));

	function itemsOfType(all: RailItem[], type: ListType): RailItem[] {
		if (type === 'all') return all;
		return onlyKind(all, type);
	}

	function emptyText(): string {
		if (listType === 'movie') return 'No movies on your list yet';
		if (listType === 'series') return 'No shows on your list yet';
		return 'Nothing saved yet';
	}

	$effect(() => {
		const profile = $activeProfile;
		if (!profile) return;
		let cancelled = false;
		fetchWatchlist(profile.id).then((result) => {
			if (cancelled) return;
			items = result;
			loaded = true;
		});
		return () => {
			cancelled = true;
		};
	});

	function open(item: RailItem) {
		goto(detailPath(item));
	}

	async function remove(item: RailItem) {
		const profile = get(activeProfile);
		if (!profile) return;
		await removeFromWatchlist(profile.id, item.id);
		items = items.filter((candidate) => candidate.id !== item.id);
	}
</script>

<div class="flex flex-col gap-6">
	<h1 class="text-3xl font-bold">Watchlist</h1>

	<div class="flex flex-wrap items-center gap-2">
		<SegmentedBar options={TYPE_OPTIONS} selected={listType} onselect={(type) => (listType = type)} />
		<FilterSelect
			label="Sort"
			showLabel={false}
			options={ORDER_OPTIONS}
			selected={order}
			onselect={(value) => (order = value as ListOrder)}
		/>
	</div>

	{#if loaded && shownItems.length === 0}
		<div class="flex flex-col items-center gap-4 py-24 text-center">
			<span class="text-6xl opacity-10">🔖</span>
			<p class="text-base-content/40">{emptyText()}</p>
			<p class="text-base-content/30 text-sm">Titles you add with My List show up here.</p>
		</div>
	{:else}
		<div class="grid grid-cols-2 gap-4 sm:grid-cols-3 md:grid-cols-4 xl:grid-cols-5 2xl:grid-cols-6">
			{#each shownItems as item (item.id)}
				<div class="group relative">
					<MediaCard
						item={{ id: item.id, title: item.title, posterUrl: item.posterUrl, subtitle: item.subtitle }}
						onclick={() => open(item)}
					/>
					<button
						type="button"
						class="bg-base-100/85 text-base-content/80 hover:bg-error absolute top-2 right-2 flex h-7 w-7 items-center justify-center rounded-full opacity-0 transition-opacity group-hover:opacity-100 hover:text-white"
						onclick={() => remove(item)}
						title="Remove from watchlist"
						aria-label="Remove {item.title} from watchlist"
					>
						<XIcon size={14} weight="bold" />
					</button>
				</div>
			{/each}
		</div>
	{/if}
</div>
