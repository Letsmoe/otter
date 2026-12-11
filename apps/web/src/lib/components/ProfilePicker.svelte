<script lang="ts">
	import { onMount } from 'svelte';
	import { otter } from '@letsmoe/otter-app/api';
	import { activeProfile, avatarFor, type Profile } from '@letsmoe/otter-app/profile';
	import ProfileCreate from './ProfileCreate.svelte';
	import ProfileEditor from './ProfileEditor.svelte';
	import { PROFILE_SELECT } from '$lib/profileSelect';
	import PlusIcon from 'phosphor-svelte/lib/PlusIcon';
	import PencilSimpleIcon from 'phosphor-svelte/lib/PencilSimpleIcon';
	import LockSimpleIcon from 'phosphor-svelte/lib/LockSimpleIcon';
	import CheckIcon from 'phosphor-svelte/lib/CheckIcon';

	let profiles = $state<Profile[]>([]);
	let loading = $state(true);
	let creating = $state(false);
	let managing = $state(false);
	let editing = $state<Profile | null>(null);

	// PIN entry state for the profile being unlocked.
	let pinFor = $state<Profile | null>(null);
	// What a correct PIN leads to: opening the profile or editing it.
	let pinThen = $state<'open' | 'edit'>('open');
	let pin = $state('');
	let pinError = $state('');
	let verifying = $state(false);

	async function loadProfiles() {
		loading = true;
		try {
			const data = await otter.query({
				profiles: PROFILE_SELECT
			});
			profiles = data.profiles;
		} catch {
			profiles = [];
		} finally {
			loading = false;
		}
	}

	onMount(loadProfiles);

	// Profiles without a PIN open directly; locked ones need it to be opened or edited.
	function select(p: Profile) {
		if (managing) pinThen = 'edit';
		else pinThen = 'open';
		if (!p.hasPin && managing) {
			editing = p;
			return;
		}
		if (!p.hasPin) {
			activeProfile.login(p);
			return;
		}
		pinFor = p;
		pin = '';
		pinError = '';
	}

	function onPinInput(e: Event) {
		const input = e.currentTarget as HTMLInputElement;
		pin = input.value.replace(/\D/g, '').slice(0, 4);
	}

	function pinErrorMessage(waitSeconds: number): string {
		if (waitSeconds > 0) return `Too many attempts. Wait ${waitSeconds}s.`;
		return 'Incorrect PIN';
	}

	function unlock(profile: Profile) {
		pinFor = null;
		if (pinThen === 'edit') {
			editing = profile;
			return;
		}
		activeProfile.login(profile);
	}

	// Keeps the signed-in profile in step with what was edited.
	function finishEdit(updated: Profile | null) {
		if (updated && $activeProfile?.id === updated.id) activeProfile.update(updated);
		editing = null;
		loadProfiles();
	}

	function finishDelete(deleted: Profile) {
		if ($activeProfile?.id === deleted.id) activeProfile.logout();
		finishEdit(null);
	}

	async function verify() {
		if (!pinFor || pin.length !== 4) return;
		verifying = true;
		pinError = '';
		try {
			const data = await otter.mutation({
				verifyPin: { __args: { profileId: pinFor.id, pin }, success: true, waitSeconds: true }
			});
			if (data.verifyPin.success) {
				unlock(pinFor);
				return;
			}
			pinError = pinErrorMessage(data.verifyPin.waitSeconds);
		} catch (e) {
			pinError = e instanceof Error ? e.message : 'Verification failed';
		} finally {
			verifying = false;
		}
	}
</script>

<div class="bg-base-100 fixed inset-0 z-50 flex flex-col items-center justify-center gap-10 p-6">
	{#if creating}
		<ProfileCreate
			oncreated={(p) => {
				creating = false;
				loadProfiles();
				activeProfile.login(p);
			}}
			oncancel={() => (creating = false)}
		/>
	{:else if editing}
		<ProfileEditor
			profile={editing}
			onsaved={finishEdit}
			ondeleted={finishDelete}
			oncancel={() => (editing = null)}
		/>
	{:else if pinFor}
		<div class="flex flex-col items-center gap-5">
			<img src={avatarFor(pinFor)} alt={pinFor.name} class="h-24 w-24 rounded-2xl" />
			<h2 class="text-xl font-semibold">{pinFor.name}</h2>
			<p class="text-base-content/50 text-sm">Enter your 4-digit PIN</p>
			<input
				type="password"
				inputmode="numeric"
				class="input input-bordered w-40 text-center text-2xl tracking-[0.5em]"
				value={pin}
				oninput={onPinInput}
				onkeydown={(e) => e.key === 'Enter' && verify()}
			/>
			{#if pinError}<p class="text-error text-sm">{pinError}</p>{/if}
			<div class="flex gap-2">
				<button class="btn btn-ghost" onclick={() => (pinFor = null)}>Back</button>
				<button class="btn btn-primary" onclick={verify} disabled={pin.length !== 4 || verifying}>
					{#if verifying}<span class="loading loading-spinner loading-sm"></span>{/if}
					Unlock
				</button>
			</div>
		</div>
	{:else}
		<h1 class="text-3xl font-bold">
			{#if managing}Manage profiles{:else}Who's watching?{/if}
		</h1>
		{#if loading}
			<span class="loading loading-spinner loading-lg text-primary"></span>
		{:else}
			<div class="flex flex-wrap items-start justify-center gap-6">
				{#each profiles as p (p.id)}
					<button
						class="group flex w-28 flex-col items-center gap-2"
						onclick={() => select(p)}
					>
						<span class="relative block h-28 w-28">
							<img
								src={avatarFor(p)}
								alt={p.name}
								class="ring-base-300 group-hover:ring-primary h-28 w-28 rounded-2xl ring-2 transition-all"
							/>
							{#if managing}
								<span class="absolute inset-0 flex items-center justify-center rounded-2xl bg-black/55">
									<PencilSimpleIcon size={30} />
								</span>
							{/if}
						</span>
						<span class="flex items-center gap-1 text-sm font-medium">
							{p.name}
							{#if p.hasPin}<LockSimpleIcon size={12} class="opacity-50" />{/if}
						</span>
						{#if p.isChild}<span class="badge badge-sm badge-ghost">Kids</span>{/if}
					</button>
				{/each}

				{#if !managing}
				<button
					class="group flex w-28 flex-col items-center gap-2"
					onclick={() => (creating = true)}
				>
					<div
						class="border-base-300 group-hover:border-primary flex h-28 w-28 items-center justify-center rounded-2xl border border-dashed transition-all"
					>
						<PlusIcon size={36} class="opacity-40" />
					</div>
					<span class="text-base-content/50 text-sm">Add profile</span>
				</button>
				{/if}
			</div>
			{#if profiles.length > 0}
				<button class="btn btn-ghost" onclick={() => (managing = !managing)}>
					{#if managing}<CheckIcon size={16} /> Done{:else}<PencilSimpleIcon size={16} /> Manage profiles{/if}
				</button>
			{/if}
		{/if}
	{/if}
</div>
