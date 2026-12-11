<script lang="ts">
	// Watch Together over the page: the room, and once in one, the chat.
	import XIcon from 'phosphor-svelte/lib/XIcon';
	import { together } from './together.svelte';
	import TogetherPanel from './TogetherPanel.svelte';
	import TogetherChat from './TogetherChat.svelte';

	function onWindowKeydown(event: KeyboardEvent) {
		if (event.key === 'Escape' && together.sheetOpen) together.closeSheet();
	}
</script>

<svelte:window onkeydown={onWindowKeydown} />

{#if together.sheetOpen}
	<div class="fixed inset-0 z-50 flex items-center justify-center p-6">
		<button
			class="absolute inset-0 cursor-default bg-black/60"
			aria-label="Close"
			onclick={() => together.closeSheet()}
		></button>
		<div
			class="border-base-300 bg-base-200 relative flex max-h-[85vh] w-full max-w-md flex-col gap-4 overflow-y-auto rounded-xl border p-6 shadow-2xl"
			role="dialog"
			aria-modal="true"
			aria-label="Watch Together"
		>
			<button
				class="text-base-content/60 hover:bg-base-300 hover:text-base-content absolute top-3 right-3 flex h-8 w-8 items-center justify-center rounded-md transition-colors"
				aria-label="Close"
				onclick={() => together.closeSheet()}
			>
				<XIcon size={16} />
			</button>
			{#key together.inviteCode}
				<TogetherPanel initialCode={together.inviteCode} />
			{/key}
			{#if together.open}
				<div class="flex h-80 shrink-0 flex-col border-t border-white/10 pt-4">
					<TogetherChat />
				</div>
			{/if}
		</div>
	</div>
{/if}
