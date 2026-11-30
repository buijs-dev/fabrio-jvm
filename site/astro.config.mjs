import { defineConfig } from 'astro/config';
import starlight from '@astrojs/starlight';
import fondamenta from '@buijs-dev/fondamenta/starlight';
import { loadEnv } from 'vite';

// Where the site is served: https://fabrio.buijs.dev/ (public/CNAME). SITE_URL and SITE_BASE, from the environment
// or .env (written by CI, see .github/workflows/pages.yml), override it, for example for a preview elsewhere.
const env = { ...loadEnv('production', process.cwd(), 'SITE_'), ...process.env };
const site = env.SITE_URL || 'https://fabrio.buijs.dev';
const base = env.SITE_BASE || '/';

// The sections per profile (modules, errors, scenarios) come with the slice of that profile.
export default defineConfig({
    site,
    base,
    trailingSlash: 'always',
    integrations: [
        starlight({
            title: 'Fabrio',
            description: 'The opinionated framework on Rialto: libraries and code generation for Kotlin services on Quarkus',
            // The shared style of the buijs-dev sites, in Fabrio's colours.
            plugins: [fondamenta({ product: 'fabrio' })],
            social: [{ icon: 'github', label: 'GitHub', href: 'https://github.com/buijs-dev/fabrio-jvm' }],
            editLink: { baseUrl: 'https://github.com/buijs-dev/fabrio-jvm/edit/develop/site/' },
            sidebar: [
                { label: 'Start', items: [{ slug: 'index', label: 'Introduction' }, { slug: 'getting-started' }] },
                { label: 'Reference', items: [{ slug: 'releases' }] },
            ],
        }),
    ],
});
