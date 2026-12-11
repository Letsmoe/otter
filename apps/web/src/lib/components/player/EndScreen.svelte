<script lang="ts">
	// Shown when playback ends: title and rating, close, and for episodes a
	// "Next Episode" button that fills up and starts on its own.
	import { onMount } from 'svelte';
	import XIcon from 'phosphor-svelte/lib/XIcon';
	import PlayIcon from 'phosphor-svelte/lib/PlayIcon';
	import ArrowCounterClockwiseIcon from 'phosphor-svelte/lib/ArrowCounterClockwiseIcon';
	import RatingTrio from './RatingTrio.svelte';

	const NEXT_COUNTDOWN_MS = 8000;

	interface Props {
		title: string;
		mediaId?: string;
		onnext?: () => void;
		onreplay: () => void;
		onclose: () => void;
	}

	let { title, mediaId, onnext, onreplay, onclose }: Props = $props();

	onMount(() => {
		if (!onnext) return;
		const timer = setTimeout(() => onnext?.(), NEXT_COUNTDOWN_MS);
		return () => clearTimeout(timer);
	});
</script>

<div class="end-screen absolute inset-0 z-20 bg-black/75">
	<button
		type="button"
		class="absolute top-5 right-5 flex h-11 w-11 items-center justify-center rounded-full bg-white/10 transition-colors hover:bg-white/20"
		aria-label="Close player"
		onclick={onclose}
	>
		<XIcon size={22} weight="bold" />
	</button>

	<div class="absolute bottom-10 left-10 flex flex-col gap-3">
		<p class="text-3xl font-black tracking-tight">{title}</p>
		{#if mediaId}<RatingTrio {mediaId} />{/if}
	</div>

	<div class="absolute right-10 bottom-10 flex gap-3">
		<button
			type="button"
			class="flex h-11 items-center gap-2 rounded-full bg-white/10 px-5 text-sm font-semibold transition-colors hover:bg-white/20"
			onclick={onreplay}
		>
			<ArrowCounterClockwiseIcon size={18} />
			Replay
		</button>
		{#if onnext}
			<button
				type="button"
				class="relative flex h-11 items-center gap-2 overflow-hidden rounded-full bg-white/10 px-5 text-sm font-semibold"
				style:--countdown="{NEXT_COUNTDOWN_MS}ms"
				onclick={onnext}
			>
				<span class="next-fill absolute inset-y-0 left-0 bg-white"></span>
				<span class="relative flex items-center gap-2 mix-blend-difference">
					<PlayIcon size={18} weight="fill" />
					Next Episode
				</span>
			</button>
		{/if}
	</div>
</div>

<style>
	.end-screen {
		animation: end-in 400ms ease-out;
	}

	@keyframes end-in {
		from {
			opacity: 0;
		}
	}

	/* Fills left to right over the countdown, like Netflix's autoplay bar. */
	.next-fill {
		width: 0;
		animation: next-fill var(--countdown) linear forwards;
	}

	@keyframes next-fill {
		to {
			width: 100%;
		}
	}
</style>
