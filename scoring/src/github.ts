/** The headers of a call to GitHub's API, with the token when there is one. */
export function githubHeaders(token?: string): Record<string, string> {
  return {
    Accept: "application/vnd.github+json",
    "X-GitHub-Api-Version": "2022-11-28",
    "User-Agent": "muninn-scoring",
    ...(token === undefined ? {} : { Authorization: `Bearer ${token}` }),
  };
}

/** The rel="next" URL from a GitHub Link header, if there is one. */
export function nextPage(link: string | null): string | null {
  for (const part of (link ?? "").split(",")) {
    const match = /<([^>]+)>\s*;\s*rel="next"/.exec(part);
    if (match?.[1] !== undefined) {
      return match[1];
    }
  }
  return null;
}
