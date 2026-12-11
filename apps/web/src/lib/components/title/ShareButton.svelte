<script lang="ts">
	// Copies the title's link; uses the system share sheet where the browser has one.
	import ShareNetworkIcon from 'phosphor-svelte/lib/ShareNetworkIcon';
	import { notifications } from '$lib/stores/notifications';

	interface Props {
		title: string;
		url: string;
	}

	let { title, url }: Props = $props();

	async function share() {
		if (typeof navigator.share === 'function') {
			await navigator.share({ title, url }).catch(() => {});
			return;
		}
		try {
			await navigator.clipboard.writeText(url);
			notifications.push('Link copied', 'success');
		} catch {
			notifications.push('Could not copy the link', 'error');
		}
	}
</script>

<button
	type="button"
	onclick={share}
	class="flex items-center gap-2 rounded-lg bg-white/10 px-5 py-2.5 text-sm font-semibold text-white transition-colors hover:bg-white/20"
>
	<ShareNetworkIcon size={16} />
	Share
</button>
