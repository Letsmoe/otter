<script lang="ts">
	import HomeSections from '$lib/components/HomeSections.svelte';
	import SegmentedBar from '$lib/components/SegmentedBar.svelte';
	import type { MediaKind } from '@letsmoe/otter-app/discovery';

	type Category = 'all' | MediaKind;

	const CATEGORIES: { value: Category; label: string }[] = [
		{ value: 'all', label: 'For You' },
		{ value: 'movie', label: 'Movies' },
		{ value: 'series', label: 'TV Shows' }
	];

	let category = $state<Category>('all');

	function kindOf(selected: Category): MediaKind | undefined {
		if (selected === 'all') return undefined;
		return selected;
	}
</script>

<div class="flex flex-col gap-4">
	<!-- Sticky so the focus scrolling of the hero never pushes the switch out of reach. -->
	<div class="sticky top-0 z-30 -mx-6 -mt-6 px-6 py-3 bg-base-100/80 backdrop-blur">
		<SegmentedBar options={CATEGORIES} selected={category} onselect={(chosen) => (category = chosen)} />
	</div>

	{#key category}
		<HomeSections kind={kindOf(category)} />
	{/key}
</div>
