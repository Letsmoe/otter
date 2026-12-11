<script module lang="ts">
	export interface PlayerSource {
		id: string;
		label: string;
		plugin: string;
	}
</script>

<script lang="ts">
	// The title's other links; switching keeps the playback position.
	import CheckIcon from 'phosphor-svelte/lib/CheckIcon';
	import PlayerPanel from './PlayerPanel.svelte';

	interface Props {
		sources: PlayerSource[];
		currentSourceId?: string;
		onsource: (sourceId: string) => void;
		onclose: () => void;
	}

	let { sources, currentSourceId, onsource, onclose }: Props = $props();

	function rowClass(sourceId: string): string {
		if (sourceId === currentSourceId) return 'font-bold text-white';
		return 'text-white/60 hover:text-white';
	}
</script>

<PlayerPanel title="Sources" {onclose}>
	<div class="no-scrollbar flex flex-col overflow-y-auto">
		{#each sources as source (source.id)}
			<button
				type="button"
				class="flex items-center gap-3 rounded-lg px-2 py-2.5 text-left text-sm transition-colors hover:bg-white/5 {rowClass(
					source.id
				)}"
				onclick={() => onsource(source.id)}
			>
				<span class="w-5 shrink-0">
					{#if source.id === currentSourceId}<CheckIcon size={18} />{/if}
				</span>
				<span class="min-w-0 flex-1 truncate">{source.label}</span>
				<span
					class="shrink-0 rounded-full bg-white/10 px-2 py-0.5 text-[11px] font-medium text-white/70"
				>
					{source.plugin}
				</span>
			</button>
		{/each}
	</div>
</PlayerPanel>
