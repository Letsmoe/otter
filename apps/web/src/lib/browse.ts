import type { MediaKind } from '@letsmoe/otter-app/discovery';

/** Full browse grid of one kind, narrowed to a genre when given. */
export function browsePath(kind: MediaKind, genre = ''): string {
	let base = '/movies/all';
	if (kind === 'series') base = '/series/all';
	if (!genre) return base;
	return `${base}?genre=${encodeURIComponent(genre)}`;
}

/** "See all" link of a title page's genre rail; other rails have no grid to open. */
export function titleRailSeeAll(
	railKey: string,
	genres: string[],
	kind: MediaKind
): { href: string; label: string } | undefined {
	if (railKey !== 'genre' || genres.length === 0) return undefined;
	return { href: browsePath(kind, genres[0]), label: `All ${genres[0]}` };
}
