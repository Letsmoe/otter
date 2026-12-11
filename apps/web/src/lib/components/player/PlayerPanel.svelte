<script lang="ts">
	// Side panel over the right edge of the player (sources, episodes, captions,
	// Watch Together). Clicking the video area or pressing Escape closes it.
	import type { Snippet } from 'svelte';
	import XIcon from 'phosphor-svelte/lib/XIcon';

	interface Props {
		title: string;
		/** Wider panels fit episode cards. */
		wide?: boolean;
		onclose: () => void;
		children: Snippet;
	}

	let { title, wide = false, onclose, children }: Props = $props();

	function widthClass(): string {
		if (wide) return 'w-[28rem]';
		return 'w-96';
	}
</script>

<button
	type="button"
	class="absolute inset-0 z-10 cursor-default"
	aria-label="Close panel"
	onclick={onclose}
></button>
<div
	class="panel absolute top-4 right-4 bottom-4 z-20 flex max-w-[calc(100%-2rem)] flex-col overflow-hidden rounded-2xl bg-black/80 text-white shadow-2xl ring-1 ring-white/10 backdrop-blur-2xl {widthClass()}"
	role="dialog"
	aria-label={title}
>
	<div class="flex items-center justify-between gap-3 px-5 pt-4 pb-3">
		<h2 class="text-base font-bold">{title}</h2>
		<button
			type="button"
			class="flex h-8 w-8 items-center justify-center rounded-full bg-white/10 transition-colors hover:bg-white/20"
			aria-label="Close"
			onclick={onclose}
		>
			<XIcon size={16} weight="bold" />
		</button>
	</div>
	<div class="flex min-h-0 flex-1 flex-col px-5 pb-5">
		{@render children()}
	</div>
</div>

<style>
	.panel {
		animation: panel-in 260ms cubic-bezier(0.22, 1, 0.36, 1);
	}

	@keyframes panel-in {
		from {
			opacity: 0;
			translate: 24px 0;
		}
	}

	@media (prefers-reduced-motion: reduce) {
		.panel {
			animation: none;
		}
	}
</style>
