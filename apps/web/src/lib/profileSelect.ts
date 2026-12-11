// Profile fields every screen that creates, edits or signs in a profile asks for.
export const PROFILE_SELECT = {
	id: true,
	name: true,
	avatarUrl: true,
	hasPin: true,
	isChild: true,
	languages: true,
	subtitlesEnabled: true,
	subtitleLanguage: true,
	subtitleSize: true,
	subtitleStyle: true,
	voiceBoost: true
} as const;
