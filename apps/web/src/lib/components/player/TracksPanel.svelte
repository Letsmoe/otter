<script module lang="ts">
	export interface AudioTrack {
		index: number;
		label: string;
	}
</script>

<script lang="ts">
	// Audio track, captions (file, size and timing) and voice boost of the current title.
	import CheckIcon from 'phosphor-svelte/lib/CheckIcon';
	import MinusIcon from 'phosphor-svelte/lib/MinusIcon';
	import PlusIcon from 'phosphor-svelte/lib/PlusIcon';
	import {
		SUBTITLE_SIZE_CHOICES,
		type CaptionTrack,
		type SubtitleSize
	} from '@letsmoe/otter-app/captions';
	import Toggle from '$lib/components/Toggle.svelte';
	import PlayerPanel from './PlayerPanel.svelte';

	interface Props {
		audioTracks: AudioTrack[];
		audioIndex: number;
		captionTracks: CaptionTrack[];
		/** null = captions off. */
		selectedCaptionKey: string | null;
		captionSize: SubtitleSize;
		/** Seconds the captions are shifted; positive shows them later. */
		captionOffsetSeconds: number;
		voiceBoostOn: boolean;
		onaudio: (index: number) => void;
		oncaption: (key: string | null) => void;
		onsize: (size: SubtitleSize) => void;
		onoffset: (seconds: number) => void;
		onvoiceboost: (enabled: boolean) => void;
		onclose: () => void;
	}

	const OFFSET_STEP_SECONDS = 0.5;

	let {
		audioTracks,
		audioIndex,
		captionTracks,
		selectedCaptionKey,
		captionSize,
		captionOffsetSeconds,
		voiceBoostOn,
		onaudio,
		oncaption,
		onsize,
		onoffset,
		onvoiceboost,
		onclose
	}: Props = $props();

	function rowClass(selected: boolean): string {
		if (selected) return 'font-bold text-white';
		return 'text-white/60 hover:text-white';
	}

	function sizeButtonClass(size: SubtitleSize): string {
		if (size === captionSize) return 'bg-white text-black';
		return 'bg-white/10 text-white/70 hover:bg-white/20';
	}

	function offsetLabel(): string {
		if (captionOffsetSeconds === 0) return 'In sync';
		if (captionOffsetSeconds > 0) return `+${captionOffsetSeconds.toFixed(1)}s`;
		return `${captionOffsetSeconds.toFixed(1)}s`;
	}
</script>

{#snippet row(selected: boolean, label: string, detail: string | null, onpick: () => void)}
	<button
		type="button"
		class="flex items-center gap-3 rounded-lg px-2 py-2 text-left text-sm transition-colors hover:bg-white/5 {rowClass(
			selected
		)}"
		onclick={onpick}
	>
		<span class="w-5 shrink-0">{#if selected}<CheckIcon size={18} />{/if}</span>
		<span class="flex min-w-0 flex-1 flex-col">
			<span class="truncate">{label}</span>
			{#if detail}<span class="truncate text-xs font-normal text-white/45">{detail}</span>{/if}
		</span>
	</button>
{/snippet}

<PlayerPanel title="Audio & Subtitles" {onclose}>
	<div class="no-scrollbar flex min-h-0 flex-1 flex-col gap-5 overflow-y-auto">
		{#if audioTracks.length > 1}
			<section class="flex flex-col gap-1">
				<h3 class="px-2 text-xs font-semibold tracking-wide text-white/45 uppercase">Audio</h3>
				{#each audioTracks as track (track.index)}
					{@render row(track.index === audioIndex, track.label, null, () => onaudio(track.index))}
				{/each}
			</section>
		{/if}

		<section class="flex flex-col gap-1">
			<h3 class="px-2 text-xs font-semibold tracking-wide text-white/45 uppercase">Subtitles</h3>
			{@render row(selectedCaptionKey === null, 'Off', null, () => oncaption(null))}
			{#each captionTracks as track (track.key)}
				{@render row(selectedCaptionKey === track.key, track.label, track.detail, () =>
					oncaption(track.key)
				)}
			{:else}
				<p class="px-2 py-2 text-sm text-white/45">No captions found</p>
			{/each}
		</section>

		<section class="flex flex-col gap-2 px-2">
			<h3 class="text-xs font-semibold tracking-wide text-white/45 uppercase">Caption look</h3>
			<div class="flex gap-2">
				{#each SUBTITLE_SIZE_CHOICES as choice (choice.size)}
					<button
						type="button"
						class="h-8 flex-1 rounded-lg text-sm font-semibold transition-colors {sizeButtonClass(
							choice.size
						)}"
						onclick={() => onsize(choice.size)}
					>
						{choice.name}
					</button>
				{/each}
			</div>
			<div class="mt-1 flex items-center justify-between gap-3">
				<span class="text-sm text-white/80">Timing</span>
				<div class="flex items-center gap-2">
					<button
						type="button"
						class="flex h-8 w-8 items-center justify-center rounded-full bg-white/10 transition-colors hover:bg-white/20"
						aria-label="Show captions earlier"
						onclick={() => onoffset(captionOffsetSeconds - OFFSET_STEP_SECONDS)}
					>
						<MinusIcon size={14} weight="bold" />
					</button>
					<span class="w-14 text-center text-sm tabular-nums">{offsetLabel()}</span>
					<button
						type="button"
						class="flex h-8 w-8 items-center justify-center rounded-full bg-white/10 transition-colors hover:bg-white/20"
						aria-label="Show captions later"
						onclick={() => onoffset(captionOffsetSeconds + OFFSET_STEP_SECONDS)}
					>
						<PlusIcon size={14} weight="bold" />
					</button>
				</div>
			</div>
		</section>

		<section class="flex items-center justify-between gap-3 px-2">
			<div class="flex flex-col">
				<span class="text-sm text-white/80">Voice boost</span>
				<span class="text-xs text-white/45">Lifts dialogue over music and effects</span>
			</div>
			<Toggle checked={voiceBoostOn} onchange={onvoiceboost} ariaLabel="Voice boost" />
		</section>
	</div>
</PlayerPanel>
