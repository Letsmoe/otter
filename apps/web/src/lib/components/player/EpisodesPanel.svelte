<script module lang="ts">
	export interface PlayerEpisode {
		id: string;
		seasonNumber: number;
		episodeNumber: number;
		name: string | null;
		overview: string | null;
		stillUrl: string | null;
		// Watch fraction (0..1); undefined when unwatched.
		progress?: number;
	}
</script>

<script lang="ts">
	// The series' episodes: season switch on top, the season's episodes as a
	// list with stills, the playing one marked.
	import { onMount } from 'svelte';
	import PlayIcon from 'phosphor-svelte/lib/PlayIcon';
	import PlayerPanel from './PlayerPanel.svelte';

	interface Props {
		episodes: PlayerEpisode[];
		currentEpisodeId?: string;
		onepisode: (episodeId: string) => void;
		onclose: () => void;
	}

	let { episodes, currentEpisodeId, onepisode, onclose }: Props = $props();

	let seasonNumbers = $derived([...new Set(episodes.map((episode) => episode.seasonNumber))]);
	let shownSeason = $state(currentSeason());
	let seasonEpisodes = $derived(episodes.filter((episode) => episode.seasonNumber === shownSeason));
	let list = $state<HTMLDivElement>();

	function currentSeason(): number {
		const current = episodes.find((episode) => episode.id === currentEpisodeId);
		if (current) return current.seasonNumber;
		if (episodes.length > 0) return episodes[0].seasonNumber;
		return 1;
	}

	function seasonLabel(seasonNumber: number): string {
		if (seasonNumber === 0) return 'Specials';
		return `Season ${seasonNumber}`;
	}

	function episodeName(episode: PlayerEpisode): string {
		if (episode.name) return episode.name;
		return `Episode ${episode.episodeNumber}`;
	}

	function seasonButtonClass(seasonNumber: number): string {
		if (seasonNumber === shownSeason) return 'bg-white text-black';
		return 'bg-white/10 text-white/70 hover:bg-white/20';
	}

	function thumbnailClass(episodeId: string): string {
		if (episodeId === currentEpisodeId) return 'ring-2 ring-white';
		return '';
	}

	onMount(() => {
		list?.querySelector('[data-current]')?.scrollIntoView({ block: 'center' });
	});
</script>

<PlayerPanel title="Episodes" wide {onclose}>
	<div class="no-scrollbar mb-3 flex gap-2 overflow-x-auto">
		{#each seasonNumbers as seasonNumber (seasonNumber)}
			<button
				type="button"
				class="h-8 shrink-0 rounded-full px-3.5 text-sm font-semibold transition-colors {seasonButtonClass(
					seasonNumber
				)}"
				onclick={() => (shownSeason = seasonNumber)}
			>
				{seasonLabel(seasonNumber)}
			</button>
		{/each}
	</div>

	<div bind:this={list} class="no-scrollbar flex min-h-0 flex-1 flex-col gap-3 overflow-y-auto">
		{#each seasonEpisodes as episode (episode.id)}
			<button
				type="button"
				class="group flex gap-3 rounded-xl p-1.5 text-left transition-colors hover:bg-white/5"
				data-current={episode.id === currentEpisodeId || undefined}
				onclick={() => onepisode(episode.id)}
			>
				<div
					class="relative aspect-video w-36 shrink-0 self-start overflow-hidden rounded-lg bg-white/5 {thumbnailClass(
						episode.id
					)}"
				>
					{#if episode.stillUrl}
						<img src={episode.stillUrl} alt="" loading="lazy" class="h-full w-full object-cover" />
					{/if}
					<span
						class="absolute inset-0 m-auto flex h-9 w-9 items-center justify-center rounded-full bg-black/60 opacity-0 transition-opacity group-hover:opacity-100"
					>
						<PlayIcon size={16} weight="fill" />
					</span>
					{#if episode.progress !== undefined}
						<div class="absolute inset-x-0 bottom-0 h-1 bg-white/20">
							<div class="bg-primary h-full" style:width="{episode.progress * 100}%"></div>
						</div>
					{/if}
				</div>
				<div class="flex min-w-0 flex-1 flex-col gap-1">
					<p class="line-clamp-1 text-sm font-semibold">
						{episode.episodeNumber}. {episodeName(episode)}
					</p>
					{#if episode.overview}
						<p class="line-clamp-3 text-xs leading-snug text-white/60">{episode.overview}</p>
					{/if}
				</div>
			</button>
		{/each}
	</div>
</PlayerPanel>
