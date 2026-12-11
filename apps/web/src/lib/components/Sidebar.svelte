<script lang="ts">
	import { page } from '$app/stores';
	import MagnifyingGlassIcon from 'phosphor-svelte/lib/MagnifyingGlassIcon';
	import CompassIcon from 'phosphor-svelte/lib/CompassIcon';
	import FilmSlateIcon from 'phosphor-svelte/lib/FilmSlateIcon';
	import BookmarkSimpleIcon from 'phosphor-svelte/lib/BookmarkSimpleIcon';
	import ClockCounterClockwiseIcon from 'phosphor-svelte/lib/ClockCounterClockwiseIcon';
	import DownloadSimpleIcon from 'phosphor-svelte/lib/DownloadSimpleIcon';
	import PlugsIcon from 'phosphor-svelte/lib/PlugsIcon';
	import GearSixIcon from 'phosphor-svelte/lib/GearSixIcon';
	import FilmReelIcon from 'phosphor-svelte/lib/FilmReelIcon';
	import BellIcon from 'phosphor-svelte/lib/BellIcon';
	import SignOutIcon from 'phosphor-svelte/lib/SignOutIcon';
	import UsersThreeIcon from 'phosphor-svelte/lib/UsersThreeIcon';
	import { together } from './together/together.svelte';
	import { onMount, type Component } from 'svelte';
	import VpnGuard from './VpnGuard.svelte';
	import { activeProfile, avatarFor } from '@letsmoe/otter-app/profile';
	import { fetchUnreadNotificationCount } from '@letsmoe/otter-app/notifications';

	type NavEntry = {
		key: string;
		label: string;
		icon: Component;
		href: string;
		// Match the route exactly rather than by prefix (e.g. /search).
		exact?: boolean;
	};

	const entries: NavEntry[] = [
		{ key: 'search', label: 'Search', icon: MagnifyingGlassIcon, href: '/search', exact: true },
		{ key: 'explore', label: 'Explore', icon: CompassIcon, href: '/movies' },
		{ key: 'library', label: 'Library', icon: FilmSlateIcon, href: '/library' },
		{ key: 'notifications', label: 'Notifications', icon: BellIcon, href: '/notifications' },
		{ key: 'watchlist', label: 'Watchlist', icon: BookmarkSimpleIcon, href: '/watchlist' },
		{ key: 'history', label: 'History', icon: ClockCounterClockwiseIcon, href: '/history' },
		{ key: 'downloads', label: 'Downloads', icon: DownloadSimpleIcon, href: '/downloads' },
		{ key: 'plugins', label: 'Plugins', icon: PlugsIcon, href: '/plugins' },
		{ key: 'settings', label: 'Settings', icon: GearSixIcon, href: '/settings' }
	];

	const UNREAD_POLL_INTERVAL_MS = 60000;

	let unreadCount = $state(0);

	async function refreshUnreadCount() {
		const profile = $activeProfile;
		if (!profile) {
			unreadCount = 0;
			return;
		}
		unreadCount = await fetchUnreadNotificationCount(profile.id);
	}

	// Refresh on profile switch and on every page change; opening /notifications marks all read.
	$effect(() => {
		void $page.url.pathname;
		refreshUnreadCount();
	});

	onMount(() => {
		const timer = setInterval(refreshUnreadCount, UNREAD_POLL_INTERVAL_MS);
		return () => clearInterval(timer);
	});

	function profileLinkClass(): string {
		if ($page.url.pathname === '/profile') return 'bg-base-300 text-base-content';
		return 'text-base-content/70';
	}

	function badgeText(count: number): string {
		if (count > 99) return '99+';
		return String(count);
	}

	function isActive(entry: NavEntry): boolean {
		if (entry.exact) return $page.url.pathname === entry.href;
		return $page.url.pathname.startsWith(entry.href);
	}
</script>

<!-- Persistent desktop sidebar: full height, never scrolls with the content. -->
<aside
	class="border-base-300 bg-base-200 flex h-screen w-60 shrink-0 flex-col border-r"
	role="navigation"
	aria-label="Main menu"
>
	<!-- Header -->
	<div class="border-base-300 flex h-14 shrink-0 items-center gap-2 border-b px-4">
		<span class="text-primary shrink-0"><FilmReelIcon size={22} weight="fill" /></span>
		<span class="text-base-content text-base font-semibold tracking-tight">Otter</span>
	</div>

	<nav class="flex flex-1 flex-col gap-0.5 overflow-y-auto p-2">
		{#each entries as entry (entry.key)}
			{@const active = isActive(entry)}
			<a
				href={entry.href}
				class="flex h-9 items-center gap-2 rounded-md px-2 text-[13px] font-medium transition-colors duration-150 {active
					? 'bg-base-300 text-base-content'
					: 'text-base-content/60 hover:bg-base-300/50 hover:text-base-content'}"
			>
				<span class="flex h-5 w-5 shrink-0 items-center justify-center">
					<entry.icon size={17} weight={active ? 'fill' : 'regular'} />
				</span>
				<span class="flex-1 text-left">{entry.label}</span>
				{#if entry.key === 'notifications' && unreadCount > 0}
					<span
						class="bg-error flex h-4 min-w-4 items-center justify-center rounded-full px-1 text-[10px] font-semibold text-white"
					>
						{badgeText(unreadCount)}
					</span>
				{/if}
			</a>
		{/each}
		<button
			type="button"
			onclick={() => together.openSheet()}
			class="text-base-content/60 hover:bg-base-300/50 hover:text-base-content flex h-9 items-center gap-2 rounded-md px-2 text-[13px] font-medium transition-colors duration-150"
		>
			<span class="flex h-5 w-5 shrink-0 items-center justify-center">
				<UsersThreeIcon size={17} />
			</span>
			<span class="flex-1 text-left">Watch Together</span>
		</button>
	</nav>

	<!-- Current user -->
	<div class="border-base-300 flex shrink-0 flex-col gap-1 border-t p-2">
		{#if $activeProfile}
			<div class="flex items-center gap-1">
				<a
					href="/profile"
					class="hover:bg-base-300 flex h-11 min-w-0 flex-1 items-center gap-2 rounded-md px-2 transition-colors {profileLinkClass()}"
					title="Your profile"
				>
					<img
						src={avatarFor($activeProfile)}
						alt={$activeProfile.name}
						class="h-7 w-7 shrink-0 rounded-lg"
					/>
					<span class="flex-1 truncate text-left text-[13px] font-medium">{$activeProfile.name}</span>
				</a>
				<button
					type="button"
					onclick={() => activeProfile.logout()}
					class="text-base-content/50 hover:bg-base-300 hover:text-base-content flex h-11 w-9 shrink-0 items-center justify-center rounded-md transition-colors"
					title="Switch profile"
					aria-label="Switch profile"
				>
					<SignOutIcon size={16} />
				</button>
			</div>
		{/if}
	</div>

	<!-- Footer -->
	<div class="border-base-300 flex shrink-0 items-center justify-between border-t p-3">
		<VpnGuard />
		<span class="text-base-content/20 text-[9px] font-medium">v0.1.0</span>
	</div>
</aside>
