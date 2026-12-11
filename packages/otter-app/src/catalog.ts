// Discover rows backed by TMDB's catalog and the profile's watched actors.
import { otter } from './api';
import { posterUrl } from './tmdb';
import {
	TITLE_CARD_SELECT,
	mediaTypeOf,
	toRailItem,
	type MediaKind,
	type RailItem
} from './discovery';

export type CatalogTheme = 'HIDDEN_GEMS' | 'BLOCKBUSTERS' | 'FEEL_GOOD' | 'BINGEWORTHY';

export interface ThemeRail {
	theme: CatalogTheme;
	title: string;
	items: RailItem[];
}

/** A themed row, with the label it gets for one kind. */
export interface ThemeDefinition {
	theme: CatalogTheme;
	title: string;
	kinds: MediaKind[];
}

export const THEME_DEFINITIONS: ThemeDefinition[] = [
	{ theme: 'HIDDEN_GEMS', title: 'Hidden Gems', kinds: ['movie', 'series'] },
	{ theme: 'BLOCKBUSTERS', title: 'Blockbusters', kinds: ['movie'] },
	{ theme: 'FEEL_GOOD', title: 'Feel-Good', kinds: ['movie', 'series'] },
	{ theme: 'BINGEWORTHY', title: 'Bingeworthy', kinds: ['series'] }
];

/** Top rated titles of one kind from TMDB's catalog. */
export async function fetchTopRated(kind: MediaKind): Promise<RailItem[]> {
	try {
		const data = await otter.query({
			catalog: {
				__args: { mediaType: mediaTypeOf(kind), sort: 'TOP_RATED' },
				...TITLE_CARD_SELECT
			}
		});
		return data.catalog.map(toRailItem);
	} catch {
		return [];
	}
}

async function fetchTheme(kind: MediaKind, theme: CatalogTheme): Promise<RailItem[]> {
	try {
		const data = await otter.query({
			catalogTheme: {
				__args: { mediaType: mediaTypeOf(kind), theme },
				...TITLE_CARD_SELECT
			}
		});
		return data.catalogTheme.map(toRailItem);
	} catch {
		return [];
	}
}

/** Every themed row that fits the kind; rows are loaded in parallel. */
export async function fetchThemeRails(kind: MediaKind): Promise<ThemeRail[]> {
	const definitions = THEME_DEFINITIONS.filter((definition) => definition.kinds.includes(kind));
	return Promise.all(
		definitions.map(async (definition) => ({
			theme: definition.theme,
			title: definition.title,
			items: await fetchTheme(kind, definition.theme)
		}))
	);
}

export interface ActorCard {
	id: string;
	name: string;
	photoUrl: string | null;
}

/** Lead actors of what the profile watched most, to jump to their pages. */
export async function fetchWatchedActors(
	profileId: string,
	kind: MediaKind,
	limit = 15
): Promise<ActorCard[]> {
	try {
		const data = await otter.query({
			watchedActors: {
				__args: { profileId, mediaType: mediaTypeOf(kind), limit },
				id: true,
				name: true,
				profilePath: true
			}
		});
		return data.watchedActors.map((person) => ({
			id: person.id,
			name: person.name,
			photoUrl: posterUrl(person.profilePath)
		}));
	} catch {
		return [];
	}
}

export interface CoStarCard extends ActorCard {
	sharedTitles: number;
}

/** Actors who appear most often alongside a person. */
export async function fetchCoStars(personId: string, limit = 12): Promise<CoStarCard[]> {
	try {
		const data = await otter.query({
			person: {
				__args: { id: personId },
				coStars: {
					__args: { limit },
					sharedTitles: true,
					person: { id: true, name: true, profilePath: true }
				}
			}
		});
		if (!data.person) return [];
		return data.person.coStars.map((coStar) => ({
			id: coStar.person.id,
			name: coStar.person.name,
			photoUrl: posterUrl(coStar.person.profilePath),
			sharedTitles: coStar.sharedTitles
		}));
	} catch {
		return [];
	}
}

/** A person's titles that fit the profile's taste, without disliked or finished ones. */
export async function fetchPersonPicks(
	personId: string,
	profileId: string,
	limit = 20
): Promise<RailItem[]> {
	try {
		const data = await otter.query({
			person: {
				__args: { id: personId },
				recommendedFor: { __args: { profileId, limit }, ...TITLE_CARD_SELECT }
			}
		});
		if (!data.person) return [];
		return data.person.recommendedFor.map(toRailItem);
	} catch {
		return [];
	}
}
