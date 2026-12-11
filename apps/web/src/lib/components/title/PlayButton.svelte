<script lang="ts">
	// The title page's primary Play button: a light sweep while sources load,
	// one pop when the first source is ready.
	import PlayIcon from 'phosphor-svelte/lib/PlayIcon';

	interface Props {
		label: string;
		busy: boolean;
		ready: boolean;
		disabled: boolean;
		onclick: () => void;
	}

	let { label, busy, ready, disabled, onclick }: Props = $props();
</script>

<button
	type="button"
	class="play-button relative flex h-12 items-center justify-center gap-2 overflow-hidden rounded-lg bg-white px-7 text-base font-bold text-black transition-colors hover:bg-white/85 disabled:opacity-50"
	class:play-button-busy={busy}
	class:play-button-ready={ready}
	{disabled}
	{onclick}
>
	<PlayIcon size={20} weight="fill" />
	{label}
</button>

<style>
	/* A light sweep crosses the button while sources load or a link resolves. */
	.play-button-busy::after {
		content: '';
		position: absolute;
		inset: 0;
		background: linear-gradient(100deg, transparent 30%, rgb(0 0 0 / 0.12) 50%, transparent 70%);
		translate: -100% 0;
		animation: play-sweep 1.4s ease-in-out infinite;
	}

	/* Pops once when the first source arrives. */
	.play-button-ready {
		animation: play-ready 520ms cubic-bezier(0.34, 1.56, 0.64, 1);
	}

	@keyframes play-sweep {
		to {
			translate: 100% 0;
		}
	}

	@keyframes play-ready {
		0% {
			scale: 0.94;
		}
		60% {
			scale: 1.03;
		}
		100% {
			scale: 1;
		}
	}

	@media (prefers-reduced-motion: reduce) {
		.play-button-busy::after,
		.play-button-ready {
			animation: none;
		}
	}
</style>
