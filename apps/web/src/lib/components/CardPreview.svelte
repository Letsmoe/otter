<script lang="ts">
	// Hover/focus overlay on a poster: kind, year and the start of the synopsis.
	interface Props {
		item: { overview?: string | null; year?: number | null; mediaType?: string };
	}

	let { item }: Props = $props();

	function meta(): string {
		let kindLabel = 'Movie';
		if (item.mediaType === 'series') kindLabel = 'Series';
		if (!item.year) return kindLabel;
		return `${kindLabel} · ${item.year}`;
	}
</script>

{#if item.overview}
	<div
		class="card-preview absolute inset-0 flex flex-col justify-end gap-1 bg-gradient-to-t from-black via-black/80 to-transparent p-3"
	>
		<p class="text-[11px] font-semibold tracking-wide text-white/60 uppercase">{meta()}</p>
		<p class="line-clamp-5 text-xs leading-snug text-white/90">{item.overview}</p>
	</div>
{/if}
