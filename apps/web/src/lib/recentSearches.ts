const STORAGE_KEY = 'otter.recentSearches';
const MAX_RECENT_SEARCHES = 8;

export function loadRecentSearches(): string[] {
	try {
		const stored = localStorage.getItem(STORAGE_KEY);
		if (!stored) return [];
		const parsed = JSON.parse(stored);
		if (!Array.isArray(parsed)) return [];
		return parsed.filter((entry) => typeof entry === 'string');
	} catch {
		return [];
	}
}

function saveRecentSearches(searches: string[]) {
	try {
		localStorage.setItem(STORAGE_KEY, JSON.stringify(searches));
	} catch {
		// Recent searches are a convenience; storage may be unavailable.
	}
}

/** Puts a query first, without repeats, and returns the new list. */
export function rememberSearch(query: string): string[] {
	const text = query.trim();
	if (!text) return loadRecentSearches();
	const others = loadRecentSearches().filter((entry) => entry.toLowerCase() !== text.toLowerCase());
	const searches = [text, ...others].slice(0, MAX_RECENT_SEARCHES);
	saveRecentSearches(searches);
	return searches;
}

export function forgetSearch(query: string): string[] {
	const searches = loadRecentSearches().filter((entry) => entry !== query);
	saveRecentSearches(searches);
	return searches;
}
