<script lang="ts">
	// The signed-in profile: avatar and name (edit or switch), a notifications
	// and a downloads card, then My List, watch history and liked titles.
	import { goto } from '$app/navigation';
	import BellIcon from 'phosphor-svelte/lib/BellIcon';
	import DownloadSimpleIcon from 'phosphor-svelte/lib/DownloadSimpleIcon';
	import PencilSimpleIcon from 'phosphor-svelte/lib/PencilSimpleIcon';
	import SignOutIcon from 'phosphor-svelte/lib/SignOutIcon';
	import { activeProfile, avatarFor, type Profile } from '@letsmoe/otter-app/profile';
	import {
		detailPath,
		fetchHistory,
		fetchLikedTitles,
		fetchWatchlist,
		type RailItem
	} from '@letsmoe/otter-app/discovery';
	import { fetchNotifications, type NotificationItem } from '@letsmoe/otter-app/notifications';
	import { groupDownloads } from '@letsmoe/otter-app/downloads';
	import { downloads } from '$lib/stores/downloads.svelte';
	import MediaRail from '$lib/components/MediaRail.svelte';
	import ProfileEditor from '$lib/components/ProfileEditor.svelte';
	import SectionCard from '$lib/components/profile-page/SectionCard.svelte';
	import NotificationRow from '$lib/components/profile-page/NotificationRow.svelte';

	const NOTIFICATION_PREVIEW_COUNT = 3;
	const DOWNLOAD_PREVIEW_COUNT = 6;
	const HISTORY_RAIL_COUNT = 20;

	let notifications = $state<NotificationItem[]>([]);
	let notificationsLoaded = $state(false);
	let watchlist = $state<RailItem[]>([]);
	let history = $state<RailItem[]>([]);
	let liked = $state<RailItem[]>([]);
	let editing = $state(false);

	let downloadGroups = $derived(groupDownloads(downloads.items).slice(0, DOWNLOAD_PREVIEW_COUNT));

	$effect(() => {
		const profile = $activeProfile;
		if (!profile) return;
		fetchNotifications(profile.id, NOTIFICATION_PREVIEW_COUNT).then((loaded) => {
			notifications = loaded;
			notificationsLoaded = true;
		});
		fetchWatchlist(profile.id).then((loaded) => (watchlist = loaded));
		fetchHistory(profile.id, HISTORY_RAIL_COUNT).then((loaded) => (history = loaded));
		fetchLikedTitles(profile.id).then((loaded) => (liked = loaded));
	});

	$effect(() => {
		downloads.refresh();
	});

	function downloadCaption(count: number, isSeries: boolean): string {
		if (!isSeries) return 'Movie';
		if (count === 1) return '1 Episode';
		return `${count} Episodes`;
	}

	function openItem(item: RailItem) {
		goto(detailPath(item));
	}

	function saved(updated: Profile) {
		activeProfile.update(updated);
		editing = false;
	}

	function deleted() {
		activeProfile.logout();
	}
</script>

{#if editing && $activeProfile}
	<div class="fixed inset-0 z-[60] flex items-center justify-center p-4">
		<button
			type="button"
			class="absolute inset-0 bg-black/60"
			aria-label="Close"
			onclick={() => (editing = false)}
		></button>
		<div class="border-base-300 bg-base-200 relative z-10 flex max-h-full w-full max-w-xl rounded-xl border p-6 shadow-2xl">
			<ProfileEditor
				profile={$activeProfile}
				onsaved={saved}
				ondeleted={deleted}
				oncancel={() => (editing = false)}
			/>
		</div>
	</div>
{/if}

<div class="flex w-full flex-col gap-8">
	{#if $activeProfile}
		<header class="flex items-center gap-5">
			<img src={avatarFor($activeProfile)} alt="" class="h-24 w-24 rounded-2xl" />
			<div class="flex flex-col gap-3">
				<h1 class="text-3xl font-bold tracking-tight">{$activeProfile.name}</h1>
				<div class="flex gap-2">
					<button class="btn btn-sm btn-outline" onclick={() => (editing = true)}>
						<PencilSimpleIcon size={14} /> Edit profile
					</button>
					<button class="btn btn-sm btn-ghost" onclick={() => activeProfile.logout()}>
						<SignOutIcon size={14} /> Switch profile
					</button>
				</div>
			</div>
		</header>
	{/if}

	<div class="grid gap-4 lg:grid-cols-2">
		<SectionCard title="Notifications" href="/notifications" icon={BellIcon}>
			{#if notifications.length > 0}
				<div class="flex flex-col gap-1">
					{#each notifications as notification (notification.id)}
						<NotificationRow {notification} />
					{/each}
				</div>
			{:else if notificationsLoaded}
				<p class="text-base-content/50 text-sm">
					News about titles on your list, like new episodes, releases and found sources, shows up here.
				</p>
			{/if}
		</SectionCard>

		<SectionCard title="Downloads" href="/downloads" icon={DownloadSimpleIcon}>
			{#if downloadGroups.length > 0}
				<div class="no-scrollbar -mx-1 flex gap-3 overflow-x-auto px-1">
					{#each downloadGroups as group (group.titleId)}
						<a href="/downloads" class="bg-base-300/50 flex w-28 shrink-0 flex-col overflow-hidden rounded-lg">
							<span class="bg-base-300 aspect-[2/3] w-full">
								{#if group.posterUrl}
									<img src={group.posterUrl} alt={group.titleName} class="h-full w-full object-cover" />
								{/if}
							</span>
							<span class="py-2 text-center text-xs">
								{downloadCaption(group.items.length, group.titleId.startsWith('series:'))}
							</span>
						</a>
					{/each}
				</div>
			{:else}
				<a href="/search" class="text-base-content/50 hover:text-base-content text-sm transition-colors">
					Nothing downloaded yet. See what you can download.
				</a>
			{/if}
		</SectionCard>
	</div>

	{#if watchlist.length > 0}
		<MediaRail title="My List" items={watchlist} seeAll={{ href: '/watchlist', label: 'My List' }} onselect={openItem} />
	{/if}
	{#if history.length > 0}
		<MediaRail title="Watch History" items={history} seeAll={{ href: '/history', label: 'History' }} onselect={openItem} />
	{/if}
	{#if liked.length > 0}
		<MediaRail title="TV Shows & Movies You've Liked" items={liked} onselect={openItem} />
	{/if}
</div>
