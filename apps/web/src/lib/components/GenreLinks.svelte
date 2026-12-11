<script lang="ts">
	// A title's genres as small links into the browse grid of the same kind.
	import type { MediaKind } from '@letsmoe/otter-app/discovery';
	import { browsePath } from '$lib/browse';

	interface Props {
		genres: string[];
		kind: MediaKind;
	}

	let { genres, kind }: Props = $props();
</script>

{#if genres.length > 0}
	<div class="flex flex-wrap gap-2">
		{#each genres as genre (genre)}
			<a
				href={browsePath(kind, genre)}
				class="text-base-content/80 hover:bg-base-content hover:text-base-100 rounded-full bg-white/10 px-3 py-1 text-xs font-medium backdrop-blur transition-colors"
			>
				{genre}
			</a>
		{/each}
	</div>
{/if}
