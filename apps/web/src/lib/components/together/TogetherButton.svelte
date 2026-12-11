<script lang="ts">
	// Opens the Watch Together dialog; a green dot shows while a room is open.
	import { onMount } from 'svelte';
	import UsersThreeIcon from 'phosphor-svelte/lib/UsersThreeIcon';
	import { together } from './together.svelte';

	onMount(() => together.start());
</script>

<button
	type="button"
	class="relative flex items-center gap-2 rounded-lg bg-white/10 px-5 py-2.5 text-sm font-semibold text-white transition-colors hover:bg-white/20"
	onclick={() => together.openSheet()}
>
	<UsersThreeIcon size={16} />
	Watch Together
	{#if together.open}
		<span class="h-2 w-2 rounded-full bg-green-400"></span>
	{/if}
</button>
