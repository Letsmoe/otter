<script lang="ts">
	// The sources row of a title: Play (best link), the other links and a new
	// lookup. Arrow-key navigable; the page owns the player and the lookup.
	import PlayIcon from 'phosphor-svelte/lib/PlayIcon';
	import ArrowClockwiseIcon from 'phosphor-svelte/lib/ArrowClockwiseIcon';
	import SealCheckIcon from 'phosphor-svelte/lib/SealCheckIcon';
	import FocusList from './FocusList.svelte';
	import PlayButton from './title/PlayButton.svelte';
	import { formatSpeed } from '@letsmoe/otter-app/tmdb';
	import type { Stream } from '@letsmoe/otter-app/streams';
	import { notifications } from '$lib/stores/notifications';
	import type { StreamPlayback } from './player/playback.svelte';

	interface Props {
		playback: StreamPlayback;
		/** Play with the best link (or resume), as the page defines it. */
		onplay: () => void;
		/** Play one chosen link. */
		onplaysource: (stream: Stream) => void;
		/** Edge callback from the internal FocusList. */
		onedge?: (direction: 'left' | 'right' | 'up' | 'down') => void;
		/** Text of the main button, e.g. "Resume S1:E3". */
		playLabel?: string;
	}

	let { playback, onplay, onplaysource, onedge, playLabel = 'Play' }: Props = $props();

	// One FocusList entry per interactive control, so the whole sources row is
	// arrow-key navigable: Play, the more-sources toggle, search again, then each
	// alternative source once expanded.
	type SourceEntry =
		| { kind: 'play'; stream: Stream }
		| { kind: 'toggle' }
		| { kind: 'refresh' }
		| { kind: 'alternative'; stream: Stream };

	let best = $derived<Stream | undefined>(playback.streams[0]);
	let alternatives = $derived(playback.streams.slice(1));
	let showAlternatives = $state(false);

	let entries = $derived.by<SourceEntry[]>(() => {
		const list: SourceEntry[] = [];
		if (best) list.push({ kind: 'play', stream: best });
		if (alternatives.length > 0) list.push({ kind: 'toggle' });
		list.push({ kind: 'refresh' });
		if (!showAlternatives) return list;
		for (const stream of alternatives) list.push({ kind: 'alternative', stream });
		return list;
	});

	// A different title starts with the alternatives folded away.
	$effect(() => {
		if (alternatives.length === 0) showAlternatives = false;
	});

	let focusList = $state<{ focus: () => void; focusFirst: () => void }>();

	/** Enter the sources row at the Play button. */
	export function focusFirst() {
		focusList?.focusFirst();
	}

	export function focus() {
		focusList?.focus();
	}

	function activate(entry: SourceEntry) {
		if (entry.kind === 'toggle') {
			showAlternatives = !showAlternatives;
			return;
		}
		if (entry.kind === 'refresh') {
			searchAgain();
			return;
		}
		if (entry.kind === 'play') {
			onplay();
			return;
		}
		onplaysource(entry.stream);
	}

	function streamLabel(stream: Stream): string {
		if (stream.label) return stream.label;
		return stream.plugin;
	}

	function playButtonLabel(stream: Stream): string {
		if (playback.loadingId === stream.id) return 'Loading…';
		return playLabel;
	}

	function alternativeLabel(stream: Stream): string {
		if (playback.loadingId === stream.id) return 'Loading…';
		return streamLabel(stream);
	}

	function toggleLabel(): string {
		if (showAlternatives) return 'Hide sources';
		return `More sources (${alternatives.length})`;
	}

	async function searchAgain() {
		if (await playback.searchAgain()) return;
		notifications.push('Could not start a source lookup', 'error');
	}
</script>

<div class="flex flex-col gap-3">
	{#if playback.busy}
		<div class="self-start">
			<PlayButton label="Finding sources…" busy ready={false} disabled onclick={() => {}} />
		</div>
	{/if}
	<FocusList
		bind:this={focusList}
		items={entries}
		orientation="horizontal"
		ariaLabel="Sources"
		class="flex-wrap"
		scroll="top"
		onselect={(entry) => activate(entry)}
		{onedge}
	>
		{#snippet item(entry)}
			{#if entry.kind === 'play'}
				<span
					class="flex items-center gap-2 rounded-lg bg-white px-5 py-2 text-sm font-semibold text-black"
				>
					<PlayIcon size={14} weight="fill" />
					{playButtonLabel(entry.stream)}
				</span>
			{:else if entry.kind === 'toggle'}
				<span
					class="text-base-content/50 hover:text-base-content flex h-full items-center px-1 text-xs transition-colors"
				>
					{toggleLabel()}
				</span>
			{:else if entry.kind === 'refresh'}
				<span
					class="flex items-center gap-2 rounded-lg bg-white/10 px-3 py-2 text-xs text-white transition-colors hover:bg-white/20"
					title="Ask every plugin again"
				>
					<ArrowClockwiseIcon size={14} class={playback.searching ? 'animate-spin' : ''} />
					{#if playback.searching}Searching…{:else}Search again{/if}
				</span>
			{:else}
				<span
					class="flex items-center gap-1.5 rounded-full bg-white/10 px-3 py-1.5 text-xs text-white"
					title="Play from {streamLabel(entry.stream)}"
				>
					<PlayIcon size={11} weight="fill" />
					<span class="font-medium">{alternativeLabel(entry.stream)}</span>
					{#if entry.stream.playable}
						<SealCheckIcon size={12} weight="fill" class="text-success" />
					{/if}
					{#if entry.stream.quality}<span class="opacity-60">{entry.stream.quality}</span>{/if}
					{#if entry.stream.language}<span class="opacity-60">{entry.stream.language}</span>{/if}
					{#if formatSpeed(entry.stream.speedBps)}
						<span class="text-success">~{formatSpeed(entry.stream.speedBps)}</span>
					{/if}
				</span>
			{/if}
		{/snippet}
	</FocusList>

	{#if best}
		<span class="text-base-content/50 flex items-center gap-1.5 text-xs">
			{streamLabel(best)}
			{#if best.playable}
				<SealCheckIcon size={13} weight="fill" class="text-success" />
			{/if}
			{#if best.quality}<span>{best.quality}</span>{/if}
			{#if best.language}<span>{best.language}</span>{/if}
			{#if formatSpeed(best.speedBps)}
				<span class="text-success">~{formatSpeed(best.speedBps)}</span>
			{/if}
		</span>
	{:else if playback.searching}
		<p class="text-base-content/40 text-sm">Searching sources…</p>
	{:else}
		<p class="text-base-content/40 text-sm">No sources found.</p>
	{/if}
</div>
