<script lang="ts">
	// One notification: still or backdrop, a dot while unread, heading, body and age.
	import { notificationAge, type NotificationItem } from '@letsmoe/otter-app/notifications';

	interface Props {
		notification: NotificationItem;
	}

	let { notification }: Props = $props();
</script>

<a
	href={notification.href}
	class="hover:bg-base-300/60 relative flex items-center gap-4 rounded-lg py-2 pr-3 pl-5 transition-colors"
>
	{#if !notification.read}
		<span class="bg-error absolute top-1/2 left-1.5 h-2 w-2 -translate-y-1/2 rounded-full"></span>
	{/if}
	<span class="bg-base-300 aspect-video w-40 shrink-0 overflow-hidden rounded-lg">
		{#if notification.imageUrl}
			<img src={notification.imageUrl} alt="" loading="lazy" class="h-full w-full object-cover" />
		{:else}
			<span class="flex h-full items-center justify-center p-2 text-center text-xs font-semibold">
				{notification.titleName}
			</span>
		{/if}
	</span>
	<span class="flex min-w-0 flex-1 flex-col gap-0.5">
		<span class="line-clamp-1 text-sm font-semibold">{notification.heading}</span>
		<span class="text-base-content/80 line-clamp-2 text-sm">
			{notification.body || notification.titleName}
		</span>
		<span class="text-base-content/45 text-xs">{notificationAge(notification.createdAt)}</span>
	</span>
</a>
