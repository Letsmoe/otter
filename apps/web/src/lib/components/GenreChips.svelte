<script lang="ts">
	// Row of genre links that open the browse grid of one kind, filtered to that genre.
	import { fetchGenres, type MediaKind } from '@letsmoe/otter-app/discovery';
	import { browsePath } from '$lib/browse';

	interface Props {
		kind: MediaKind;
	}

	let { kind }: Props = $props();

	let genres = $state<string[]>([]);

	$effect(() => {
		fetchGenres().then((loaded) => (genres = loaded));
	});
</script>

{#if genres.length > 0}
	<nav aria-label="Browse by genre" class="flex flex-wrap gap-2">
		{#each genres as genre (genre)}
			<a
				href={browsePath(kind, genre)}
				class="bg-base-200 text-base-content/80 hover:bg-base-content hover:text-base-100 focus-visible:bg-base-content focus-visible:text-base-100 rounded-full px-4 py-1.5 text-sm font-medium transition-colors outline-none"
			>
				{genre}
			</a>
		{/each}
	</nav>
{/if}
