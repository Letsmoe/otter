<script lang="ts">
	// Every notification of the profile; opening the page marks them read.
	import BellIcon from 'phosphor-svelte/lib/BellIcon';
	import { activeProfile } from '@letsmoe/otter-app/profile';
	import {
		fetchNotifications,
		markNotificationsRead,
		type NotificationItem
	} from '@letsmoe/otter-app/notifications';
	import NotificationRow from '$lib/components/profile-page/NotificationRow.svelte';

	const NOTIFICATION_LIMIT = 100;

	let notifications = $state<NotificationItem[]>([]);
	let loaded = $state(false);

	$effect(() => {
		const profile = $activeProfile;
		if (!profile) return;
		fetchNotifications(profile.id, NOTIFICATION_LIMIT).then((items) => {
			notifications = items;
			loaded = true;
			if (items.some((item) => !item.read)) markNotificationsRead(profile.id).catch(() => {});
		});
	});
</script>

<div class="flex w-full max-w-4xl flex-col gap-6">
	<div class="flex items-center gap-3">
		<span class="text-base-content/70"><BellIcon size={26} /></span>
		<h1 class="text-2xl font-bold tracking-tight">Notifications</h1>
	</div>

	{#if notifications.length > 0}
		<div class="border-base-300 bg-base-200 flex flex-col gap-1 rounded-xl border p-2">
			{#each notifications as notification (notification.id)}
				<NotificationRow {notification} />
			{/each}
		</div>
	{:else if loaded}
		<div class="flex flex-col items-center gap-3 py-24 text-center">
			<span class="text-base-content/20"><BellIcon size={48} /></span>
			<p class="text-base-content/40">No notifications yet</p>
			<p class="text-base-content/30 text-sm">
				News about titles on your list, like new episodes, releases and found sources, shows up here.
			</p>
		</div>
	{/if}
</div>
