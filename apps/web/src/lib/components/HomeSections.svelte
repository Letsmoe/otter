<script lang="ts">
	import { goto } from '$app/navigation';
	import Hero from './Hero.svelte';
	import MediaRail from './MediaRail.svelte';
	import { activeProfile } from '@letsmoe/otter-app/profile';
	import { sidebarFocus } from '$lib/stores/focus';
	import {
		fetchContinueWatching,
		fetchFeatured,
		fetchGenreRails,
		fetchMoreWith,
		fetchNewAndComingSoon,
		fetchRecommendationRows,
		fetchRecommended,
		fetchTrending,
		fetchWatchAgain,
		fetchWatchlist,
		detailPath,
		onlyKind,
		withoutRepeats,
		type GenreRail,
		type MediaKind,
		type MoreWithRail,
		type RailItem,
		type RecommendationRail
	} from '@letsmoe/otter-app/discovery';

	const RAIL_SIZE = 25;

	const KIND_LABELS: Record<MediaKind, { plural: string; newRow: string }> = {
		movie: { plural: 'Movies', newRow: 'New & Coming Soon' },
		series: { plural: 'Shows', newRow: 'New Episodes' }
	};

	interface Props {
		/** Limits the page to movies or series; mixed recommendations when omitted. */
		kind?: MediaKind;
	}

	let { kind }: Props = $props();

	interface HomeRail {
		key: string;
		title: string;
		items: RailItem[];
	}

	let hero = $state<RailItem | null>(null);
	let continueItems = $state<RailItem[]>([]);
	let recommendationRails = $state<RecommendationRail[]>([]);
	let trendingItems = $state<RailItem[]>([]);
	let myListItems = $state<RailItem[]>([]);
	let newItems = $state<RailItem[]>([]);
	let recommendedItems = $state<RailItem[]>([]);
	let moreWith = $state<MoreWithRail | null>(null);
	let genreRails = $state<GenreRail[]>([]);
	let watchAgainItems = $state<RailItem[]>([]);

	// The hero needs a backdrop to render, so prefer the first candidate that
	// carries one and only fall back to a banner-less item when none qualify.
	function pickHero(items: RailItem[]): RailItem | null {
		const withBackdrop = items.find((item) => item.backdropUrl);
		if (withBackdrop) return withBackdrop;
		if (items.length > 0) return items[0];
		return null;
	}

	function mixedRails(): HomeRail[] {
		const rails: HomeRail[] = recommendationRails.map((rail) => ({
			key: `recommendation-${rail.key}`,
			title: rail.title,
			items: rail.items
		}));
		rails.push({ key: 'trending', title: 'Trending now', items: trendingItems });
		return rails;
	}

	// Rails of one kind in page order; a title only shows in the first rail that has it.
	function kindRails(mediaKind: MediaKind): HomeRail[] {
		const labels = KIND_LABELS[mediaKind];
		const heroIds: string[] = [];
		if (hero) heroIds.push(hero.id);
		const moreWithItems: RailItem[] = [];
		if (moreWith) moreWithItems.push(...moreWith.items);
		const unique = withoutRepeats(
			[
				myListItems,
				newItems,
				recommendedItems,
				trendingItems,
				moreWithItems,
				...genreRails.map((rail) => rail.items),
				watchAgainItems
			],
			heroIds
		);
		const rails: HomeRail[] = [
			{ key: 'my-list', title: 'My List', items: unique[0] },
			{ key: 'new', title: labels.newRow, items: unique[1] },
			{ key: 'recommended', title: `Recommended ${labels.plural}`, items: unique[2] },
			{ key: 'trending', title: `Trending ${labels.plural}`, items: unique[3] }
		];
		if (moreWith) {
			rails.push({ key: 'more-with', title: `More with ${moreWith.personName}`, items: unique[4] });
		}
		genreRails.forEach((rail, index) => {
			rails.push({
				key: `genre-${rail.genre}`,
				title: `${rail.genre} ${labels.plural}`,
				items: unique[5 + index]
			});
		});
		rails.push({ key: 'watch-again', title: 'Watch It Again', items: unique[5 + genreRails.length] });
		return rails;
	}

	let rails = $derived.by(() => {
		const all = kind ? kindRails(kind) : mixedRails();
		return all.filter((rail) => rail.items.length > 0);
	});

	function loadMixed(profileId: string, isCancelled: () => boolean) {
		Promise.all([
			fetchContinueWatching(profileId, RAIL_SIZE),
			fetchRecommendationRows(profileId, 8, RAIL_SIZE)
		]).then(([continueResult, recommendationResult]) => {
			if (isCancelled()) return;
			continueItems = continueResult;
			recommendationRails = recommendationResult;
			const recommended = recommendationResult.flatMap((rail) => rail.items);
			hero = pickHero([...recommended, ...continueItems, ...trendingItems]);
		});
	}

	// Each row loads on its own so fast rows don't wait for slow ones.
	function loadKind(profileId: string, mediaKind: MediaKind, isCancelled: () => boolean) {
		function load<T>(request: Promise<T>, apply: (value: T) => void) {
			request.then((value) => {
				if (!isCancelled()) apply(value);
			});
		}
		load(fetchContinueWatching(profileId, RAIL_SIZE), (items) => (continueItems = onlyKind(items, mediaKind)));
		load(fetchWatchlist(profileId), (items) => (myListItems = onlyKind(items, mediaKind)));
		load(fetchRecommended(profileId, mediaKind), (items) => (recommendedItems = items));
		load(fetchMoreWith(profileId, mediaKind), (row) => (moreWith = row));
		load(fetchGenreRails(profileId, mediaKind), (genres) => (genreRails = genres));
		load(fetchWatchAgain(profileId, mediaKind), (items) => (watchAgainItems = items));
		load(fetchFeatured(profileId, mediaKind), (featured) => (hero = featured));
	}

	// Refetch when the active profile changes. profileId is client-only
	// (localStorage), so this runs in the browser rather than an SSR loader.
	$effect(() => {
		const profile = $activeProfile;
		if (!profile) return;

		let cancelled = false;
		const isCancelled = () => cancelled;
		if (kind) loadKind(profile.id, kind, isCancelled);
		else loadMixed(profile.id, isCancelled);
		return () => {
			cancelled = true;
		};
	});

	// Trending (and new releases) are profile-independent and keep the page
	// populated on a fresh install.
	$effect(() => {
		let cancelled = false;
		fetchTrending(kind).then((items) => {
			if (cancelled) return;
			trendingItems = items;
			if (!hero && !kind) hero = pickHero(items);
		});
		if (kind) {
			fetchNewAndComingSoon(kind).then((items) => {
				if (!cancelled) newItems = items;
			});
		}
		return () => {
			cancelled = true;
		};
	});

	function openItem(item: RailItem) {
		goto(detailPath(item));
	}

	// Vertical coordination between the hero and the rails below it. Each section
	// registers a focus() ref; edges move to the previous/next present section.
	type SectionRef = { focus: () => void; focusFirst: () => void };
	let refs = $state<Record<string, SectionRef | undefined>>({});

	// Section the user last navigated to; focus returns here when the sidebar closes.
	let lastSectionKey = 'hero';

	function presentKeys(): string[] {
		const keys = ['hero'];
		if (continueItems.length > 0) keys.push('continue');
		for (const rail of rails) keys.push(rail.key);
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

	// Initial focus lands on the hero's Play button once the hero has rendered.
	let initialFocusDone = false;
	$effect(() => {
		if (hero === null || initialFocusDone) return;
		initialFocusDone = true;
		queueMicrotask(() => refs.hero?.focusFirst());
	});

	// When the sidebar drawer closes, hand focus back to the last active section.
	let sidebarWasOpen = false;
	$effect(() => {
		const open = $sidebarFocus.open;
		if (sidebarWasOpen && !open) {
			queueMicrotask(() => refs[lastSectionKey]?.focus());
		}
		sidebarWasOpen = open;
	});
</script>

<div class="flex flex-col gap-8">
	<Hero
		bind:this={refs.hero}
		item={hero}
		onplay={openItem}
		oninfo={openItem}
		onedge={() => move('hero', 'down')}
	>
		{#if continueItems.length > 0}
			<MediaRail
				bind:this={refs.continue}
				title="Continue watching"
				items={continueItems}
				variant="banner"
				scroll="top"
				onselect={openItem}
				onedge={(direction) => move('continue', direction)}
			/>
		{/if}
	</Hero>

	{#each rails as rail (rail.key)}
		<MediaRail
			bind:this={refs[rail.key]}
			title={rail.title}
			items={rail.items}
			onselect={openItem}
			onedge={(direction) => move(rail.key, direction)}
		/>
	{/each}
</div>
