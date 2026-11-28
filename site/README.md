# Site
The site at [fabrio.buijs.dev](https://fabrio.buijs.dev/).

It is built with [Astro](https://astro.build/) and [Starlight](https://starlight.astro.build/).
The pages are written here, in `src/content/docs/`.
Only the releases come from elsewhere in the repository.

## Run it locally
Use the Node version in [`.nvmrc`](.nvmrc).

Install the dependencies (once):

```shell
cd site
npm ci
```

Build the Releases page from `CHANGELOG.md`:

```shell
npm run prebuild
```

Run locally on http://localhost:4321/ with reload:

```shell
npm run dev
```

`npm run dev` does not build the Releases page.
Run `npm run prebuild` first, and again after editing `CHANGELOG.md`.

Build and preview the site as CI does (this builds the Releases page by itself):

```shell
npm run build && npm run preview
```

## Where it is served
The site is served at `https://fabrio.buijs.dev/` by default.

Override it with `SITE_URL` and `SITE_BASE`, from the environment or from `site/.env`:

```shell
SITE_URL=https://example.org
SITE_BASE=/fabrio
```

## Where the pages come from

| Source | On the site |
|---|---|
| `src/content/docs/index.mdx` | Home |
| `src/content/docs/getting-started.md` | Getting started |
| `CHANGELOG.md` | Releases |

The Releases page is written to `src/content/docs/releases.md` by [`scripts/releases.mjs`](scripts/releases.mjs).
That file is generated and ignored by git.
Edit `CHANGELOG.md`, never the copy.

## Links

After the build, [`scripts/check-links.mjs`](scripts/check-links.mjs) checks every link.
The build fails on a link to a page, file or anchor that does not exist.

Links in the content are relative.
That way the site works under any `SITE_BASE`.

## A new page
Add a Markdown file to `src/content/docs/`.

Then list its slug in the sidebar in [`astro.config.mjs`](astro.config.mjs).
The slug of `getting-started.md` is `getting-started`.

The sections per profile (modules, errors, scenarios) come with the slice of that profile.

## Deployment
[`pages.yml`](../.github/workflows/pages.yml) deploys the site to GitHub Pages on every push to `develop`.
That way the site follows every merged slice.

The repository variables `SITE_URL` and `SITE_BASE` override where it is served.

[`ci.yml`](../.github/workflows/ci.yml) builds the site on every pull request.
