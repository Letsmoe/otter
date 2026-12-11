// How captions look (colour and background); stored on the profile.
import { otter } from './api';
import { activeProfile, type Profile } from './profile';

export type SubtitleStyle = 'OUTLINE' | 'BOX' | 'YELLOW';

export const SUBTITLE_STYLE_CHOICES: { style: SubtitleStyle; name: string; description: string }[] = [
	{ style: 'OUTLINE', name: 'Outline', description: 'White with a dark outline' },
	{ style: 'BOX', name: 'Box', description: 'White on a dark box' },
	{ style: 'YELLOW', name: 'Yellow', description: 'Yellow with a dark outline' }
];

export function captionStyleOf(profile: Profile | null): SubtitleStyle {
	if (profile?.subtitleStyle) return profile.subtitleStyle;
	return 'OUTLINE';
}

/** Saves the caption look to the profile and to the signed-in profile of this app. */
export async function saveCaptionStyle(profileId: string, subtitleStyle: SubtitleStyle): Promise<void> {
	const data = await otter.mutation({
		updateProfile: { __args: { id: profileId, subtitleStyle }, subtitleStyle: true }
	});
	activeProfile.update({ subtitleStyle: data.updateProfile.subtitleStyle });
}
