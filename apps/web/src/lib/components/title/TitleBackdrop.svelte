<script lang="ts">
	// Full-bleed banner media: the backdrop, replaced by a muted looping trailer
	// once it has had a moment to load, with a mute button. The media drifts
	// slower than the page while scrolling (parallax). Fills its positioned parent.
	import SpeakerSlashIcon from 'phosphor-svelte/lib/SpeakerSlashIcon';
	import SpeakerHighIcon from 'phosphor-svelte/lib/SpeakerHighIcon';
	import { watchScrollTop } from '$lib/scroll';

	// Keeps the backdrop up while YouTube's player boots behind it.
	const TRAILER_REVEAL_DELAY_MS = 2200;
	// Share of the scroll distance the media lags behind the page.
	const PARALLAX_FACTOR = 0.4;

	interface Props {
		imageUrl: string | null;
		trailerKey: string | null;
		title: string;
	}

	let { imageUrl, trailerKey, title }: Props = $props();

	let trailerFrame = $state<HTMLIFrameElement>();
	let trailerVisible = $state(false);
	let muted = $state(true);
	let banner = $state<HTMLDivElement>();
	let scrollTop = $state(0);

	$effect(() => {
		if (!banner) return;
		return watchScrollTop(banner, (top) => (scrollTop = Math.max(0, top)));
	});

	function trailerEmbedUrl(key: string): string {
		const params = `autoplay=1&mute=1&loop=1&playlist=${key}&controls=0&modestbranding=1&rel=0&playsinline=1&enablejsapi=1&disablekb=1`;
		return `https://www.youtube-nocookie.com/embed/${key}?${params}`;
	}

	$effect(() => {
		if (!trailerKey) return;
		trailerVisible = false;
		const timer = setTimeout(() => (trailerVisible = true), TRAILER_REVEAL_DELAY_MS);
		return () => clearTimeout(timer);
	});

	function muteLabel(): string {
		if (muted) return 'Unmute trailer';
		return 'Mute trailer';
	}

	// The embed is controlled through the YouTube iframe API's postMessage commands.
	function toggleMute() {
		muted = !muted;
		let command = 'unMute';
		if (muted) command = 'mute';
		const message = JSON.stringify({ event: 'command', func: command, args: [] });
		trailerFrame?.contentWindow?.postMessage(message, '*');
	}
</script>

<div bind:this={banner} class="absolute inset-0 overflow-hidden bg-black">
	<div
		class="absolute inset-0 will-change-transform"
		style:transform="translate3d(0, {scrollTop * PARALLAX_FACTOR}px, 0) scale(1.18)"
	>
		{#if trailerKey}
			<iframe
				bind:this={trailerFrame}
				src={trailerEmbedUrl(trailerKey)}
				title="{title} trailer"
				class="pointer-events-none absolute top-1/2 left-1/2 aspect-video h-full min-w-full -translate-x-1/2 -translate-y-1/2"
				allow="autoplay; encrypted-media"
			></iframe>
		{/if}
		{#if imageUrl}
			<img
				src={imageUrl}
				alt=""
				class="absolute inset-0 h-full w-full object-cover transition-opacity duration-700"
				class:opacity-0={trailerVisible}
				aria-hidden="true"
			/>
		{/if}
	</div>

	{#if trailerKey && trailerVisible}
		<button
			type="button"
			class="absolute top-6 right-6 z-10 flex h-10 w-10 items-center justify-center rounded-full bg-black/50 text-white ring-1 ring-white/15 backdrop-blur transition-colors hover:bg-black/70"
			aria-label={muteLabel()}
			title={muteLabel()}
			onclick={toggleMute}
		>
			{#if muted}<SpeakerSlashIcon size={18} />{:else}<SpeakerHighIcon size={18} />{/if}
		</button>
	{/if}
</div>
