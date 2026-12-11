<script lang="ts">
	// Edit an existing profile: avatar, name, kids flag, PIN lock, audio
	// languages. Deleting asks for a second click.
	import { untrack } from 'svelte';
	import { otter } from '@letsmoe/otter-app/api';
	import { DEFAULT_LANGUAGES } from '@letsmoe/otter-app/languages';
	import type { Profile } from '@letsmoe/otter-app/profile';
	import TrashIcon from 'phosphor-svelte/lib/TrashIcon';
	import { PROFILE_SELECT } from '$lib/profileSelect';
	import AvatarChooser from './AvatarChooser.svelte';
	import LanguagePicker from './LanguagePicker.svelte';
	import Toggle from './Toggle.svelte';

	interface Props {
		profile: Profile;
		onsaved: (profile: Profile) => void;
		ondeleted: (profile: Profile) => void;
		oncancel: () => void;
	}

	let { profile, onsaved, ondeleted, oncancel }: Props = $props();

	// The form edits a copy of the profile it opened with.
	const initialProfile = untrack(() => profile);

	let name = $state(initialProfile.name);
	let avatarId = $state(initialProfile.avatarUrl || '');
	let isChild = $state(initialProfile.isChild);
	let languages = $state<string[]>(initialLanguages());
	let locked = $state(initialProfile.hasPin);
	let pin = $state('');
	let pinConfirm = $state('');
	let saving = $state(false);
	let error = $state('');
	let confirmingDelete = $state(false);

	function initialLanguages(): string[] {
		if (initialProfile.languages && initialProfile.languages.length > 0) {
			return [...initialProfile.languages];
		}
		return [...DEFAULT_LANGUAGES];
	}

	function digitsOnly(event: Event): string {
		const input = event.currentTarget as HTMLInputElement;
		const digits = input.value.replace(/\D/g, '').slice(0, 4);
		input.value = digits;
		return digits;
	}

	function pinFieldsEmpty(): boolean {
		return pin.length === 0 && pinConfirm.length === 0;
	}

	function pinError(): string {
		if (!locked) return '';
		if (initialProfile.hasPin && pinFieldsEmpty()) return '';
		if (!/^\d{4}$/.test(pin)) return 'The PIN must be exactly 4 digits';
		if (pin !== pinConfirm) return 'The PINs do not match';
		return '';
	}

	// An empty string removes the PIN; undefined leaves the stored one.
	function pinChange(): string | undefined {
		if (!locked && initialProfile.hasPin) return '';
		if (locked && !pinFieldsEmpty()) return pin;
		return undefined;
	}

	function validationError(): string {
		if (!name.trim()) return 'Name required';
		return pinError();
	}

	function failureMessage(failure: unknown): string {
		if (failure instanceof Error) return failure.message;
		return 'Could not save the profile';
	}

	async function save() {
		error = validationError();
		if (error) return;
		saving = true;
		try {
			const data = await otter.mutation({
				updateProfile: {
					__args: {
						id: initialProfile.id,
						name: name.trim(),
						avatarUrl: avatarId,
						isChild,
						languages,
						pin: pinChange()
					},
					...PROFILE_SELECT
				}
			});
			onsaved(data.updateProfile);
		} catch (failure) {
			error = failureMessage(failure);
		} finally {
			saving = false;
		}
	}

	async function deleteProfile() {
		saving = true;
		try {
			await otter.mutation({ deleteProfile: { __args: { id: initialProfile.id } } });
			ondeleted(initialProfile);
		} catch (failure) {
			error = failureMessage(failure);
			saving = false;
		}
	}
</script>

<div class="flex max-h-full w-full max-w-xl flex-col gap-6 overflow-y-auto">
	<h2 class="text-xl font-bold">Edit Profile</h2>

	<AvatarChooser selected={avatarId} onselect={(chosen) => (avatarId = chosen)} />

	<div class="form-control">
		<label class="label" for="edit-profile-name"><span class="label-text">Name</span></label>
		<input
			id="edit-profile-name"
			type="text"
			class="input input-bordered w-full"
			maxlength={32}
			bind:value={name}
		/>
	</div>

	<div class="flex items-center gap-3">
		<Toggle checked={isChild} onchange={(value) => (isChild = value)} ariaLabel="Child profile" />
		<span class="text-sm">Child profile <span class="text-base-content/40">(restricted access)</span></span>
	</div>

	<div class="flex flex-col gap-3">
		<div class="flex items-center gap-3">
			<Toggle checked={locked} onchange={(value) => (locked = value)} ariaLabel="Profile lock" />
			<span class="text-sm">Profile lock <span class="text-base-content/40">(ask for a 4-digit PIN)</span></span>
		</div>
		{#if locked}
			<div class="grid grid-cols-2 gap-4">
				<input
					type="password"
					inputmode="numeric"
					class="input input-bordered w-full tracking-[0.5em]"
					placeholder={initialProfile.hasPin ? 'New PIN' : 'PIN'}
					aria-label="PIN"
					maxlength={4}
					value={pin}
					oninput={(event) => (pin = digitsOnly(event))}
				/>
				<input
					type="password"
					inputmode="numeric"
					class="input input-bordered w-full tracking-[0.5em]"
					placeholder="Confirm"
					aria-label="Confirm PIN"
					maxlength={4}
					value={pinConfirm}
					oninput={(event) => (pinConfirm = digitsOnly(event))}
				/>
			</div>
			{#if initialProfile.hasPin}
				<p class="text-base-content/40 text-xs">Leave both empty to keep the current PIN.</p>
			{/if}
		{/if}
	</div>

	<div class="flex flex-col gap-2">
		<span class="text-sm">Languages <span class="text-base-content/40">(sources in these languages are tried first, in this order)</span></span>
		<LanguagePicker {languages} onchange={(chosen) => (languages = chosen)} />
	</div>

	{#if error}
		<p class="text-error text-sm">{error}</p>
	{/if}

	<div class="flex gap-3">
		<button type="button" class="btn btn-ghost flex-1" onclick={oncancel} disabled={saving}>Cancel</button>
		<button type="button" class="btn btn-primary flex-1" onclick={save} disabled={saving}>
			{#if saving}Saving…{:else}Save{/if}
		</button>
	</div>

	<div class="border-base-300 flex items-center justify-between border-t pt-4">
		{#if confirmingDelete}
			<span class="text-sm opacity-70">Delete this profile and its history?</span>
			<div class="flex gap-2">
				<button type="button" class="btn btn-ghost btn-sm" onclick={() => (confirmingDelete = false)}>
					Keep
				</button>
				<button type="button" class="btn btn-error btn-sm" onclick={deleteProfile} disabled={saving}>
					Delete
				</button>
			</div>
		{:else}
			<button
				type="button"
				class="text-base-content/60 hover:text-error flex items-center gap-2 text-sm transition-colors"
				onclick={() => (confirmingDelete = true)}
			>
				<TrashIcon size={16} />
				Delete profile
			</button>
		{/if}
	</div>
</div>
