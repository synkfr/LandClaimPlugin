<script setup>
import { ref } from 'vue'
import { withBase } from 'vitepress'
import ClaimField from './ClaimField.vue'

const featureTab = ref('vis')
const copied = ref(false)

const switchTabs = [
  {
    id: 'vis',
    title: 'Boundary culling',
    desc: 'Display entities spawn only within loaded chunks inside 64 blocks and clear across Folia regions.',
    label: 'VisualizationManager.java / limits',
    lines: [
      'DISPLAY_RANGE = 64 blocks around player',
      'Chunks filtered to world.isChunkLoaded(x, z)',
      'Per-player async generation token cancels stale tasks',
      'Switches cleanly between display_entities, particles, off'
    ]
  },
  {
    id: 'toggles',
    title: 'TNT and mobs',
    desc: 'Enable or lock TNT explosions and natural or spawner mob spawning inside every claim profile.',
    label: 'ClaimSettings.yml / runtime defaults',
    lines: [
      'tnt_enabled: false          # block primed TNT & minecarts',
      'mob_spawning_enabled: true  # natural, spawner, trial spawner',
      'pvp_enabled: false          # bypass when combat-tagged',
      'CoOwner role initializes 38 current V2 permission flags'
    ]
  },
  {
    id: 'wild',
    title: 'Permission chain',
    desc: 'Owner, role priority, per-player trust overrides, and visitor rules run cleanly on Paper and Folia.',
    label: 'PermissionResolver.java / order',
    lines: [
      '1. LandClaim admin bypass (landclaim.admin)',
      '2. Profile owner & CoOwner / custom role priority',
      '3. Individual trusted player overrides & ally flags',
      '4. Claim visitor settings or server-locked defaults'
    ]
  }
]

const trace = [
  { who: 'Owner / admin', verdict: 'Bypass', allow: true },
  { who: 'CoOwner (priority 10)', verdict: '38 V2 flags', allow: true },
  { who: 'Trusted player', verdict: 'Explicit allow', allow: true },
  { who: 'Banned player', verdict: 'Denied at border', allow: false },
  { who: 'Visitor', verdict: 'Claim or locked default', allow: false }
]

const commandRows = [
  { cmd: '/claim', scope: 'Claim chunk', note: 'Claims your current 16x16 chunk or active profile' },
  { cmd: '/claim menu settings', scope: 'Paper Dialog', note: 'Configure PvP, titles, TNT explosions, mob spawning, and Locator Bar privacy', highlight: true },
  { cmd: '/claim toggle <mode>', scope: 'Visualization', note: 'Switch between display_entities, particles, and off' },
  { cmd: '/claim ban <player>', scope: 'Moderation', note: 'Blocks claim entry at chunk borders across server restarts' },
  { cmd: '/claim admin <action>', scope: 'Administration', note: 'Supports console selectors and chunk allowance caps' }
]

const apiLines = [
  'LandClaimAPI api = LandClaimAPI.getInstance();',
  'ClaimProfile claim = api.getClaimAt(player.getLocation());',
  '',
  'if (claim != null) {',
  '    boolean tnt = claim.isTntEnabled();',
  '    boolean mobs = claim.isMobSpawningEnabled();',
  '    boolean allowed = api.hasPermission(claim, player.getUniqueId(), "BLOCK_BREAK");',
  '}'
]

const footerCols = [
  {
    title: 'User guide',
    links: [
      { text: 'Installation', link: '/guide/installation' },
      { text: 'Commands and permissions', link: '/guide/commands' },
      { text: 'Placeholders', link: '/guide/placeholders' },
      { text: 'Economy addon', link: '/guide/economy' },
      { text: 'Integrations', link: '/guide/integrations' },
      { text: 'Configuration', link: '/CONFIGURATION' },
      { text: 'FAQ', link: '/FAQ' }
    ]
  },
  {
    title: 'Developer',
    links: [
      { text: 'Public API', link: '/guide/api' },
      { text: 'Internal API', link: '/API' },
      { text: 'Architecture', link: '/ARCHITECTURE' },
      { text: 'Database schema', link: '/DATABASE' },
      { text: 'Developer guide', link: '/DEVELOPMENT' }
    ]
  },
  {
    title: 'Community',
    links: [
      { text: 'GitHub', href: 'https://github.com/synkfr/LandClaimPlugin' },
      { text: 'Discord', href: 'https://discord.gg/UAgsmk6KEr' }
    ]
  }
]

function onTabKey(e, ids, setter) {
  const idx = ids.indexOf(e.currentTarget.dataset.tab)
  if (idx === -1) return
  let next = null
  if (e.key === 'ArrowRight') next = ids[(idx + 1) % ids.length]
  else if (e.key === 'ArrowLeft') next = ids[(idx - 1 + ids.length) % ids.length]
  if (!next) return
  e.preventDefault()
  setter(next)
  document.getElementById('feat-tab-' + next)?.focus()
}

async function copyQuickCommand() {
  try {
    await navigator.clipboard.writeText('/claim menu settings')
    copied.value = true
    setTimeout(() => { copied.value = false }, 1800)
  } catch {
    copied.value = false
  }
}
</script>

<template>
  <div class="lcp-page">
    <section class="lcp-hero" aria-labelledby="lcp-hero-title">
      <ClaimField />
      <div class="lcp-container lcp-hero__inner">
        <div class="lcp-hero__copy">
          <h1 id="lcp-hero-title" class="lcp-hero__title">Chunk claims for Paper &amp; Folia 1.21.6+</h1>
          <p class="lcp-hero__lead">Roles, warps, TNT rules and Locator Bar privacy in Paper Dialogs.</p>
          <div class="lcp-actions">
            <a class="key key--primary" :href="withBase('/guide/installation')">Install plugin</a>
            <a class="key" :href="withBase('/guide/commands')">Commands</a>
          </div>
          <div class="lcp-cmd lcp-cut">
            <code>/claim menu settings</code>
            <button type="button" class="lcp-copy-btn" @click="copyQuickCommand">
              <span v-if="!copied">Copy</span>
              <span v-else>Copied</span>
            </button>
            <span class="visually-hidden" aria-live="polite">{{ copied ? 'Command copied to clipboard' : '' }}</span>
          </div>
        </div>
        <dl class="lcp-legend lcp-cut" aria-label="Map legend">
          <div><dt class="lcp-legend__glyph lcp-legend__glyph--own">[##]</dt><dd>Active claim</dd></div>
          <div><dt class="lcp-legend__glyph lcp-legend__glyph--ally">++</dt><dd>Allied chunk</dd></div>
          <div><dt class="lcp-legend__glyph">==</dt><dd>Admin claim</dd></div>
        </dl>
      </div>
    </section>

    <section class="lcp-band" aria-labelledby="lcp-tuned">
      <div class="lcp-container">
        <div class="lcp-section-head">
          <h2 id="lcp-tuned" class="lcp-section-title">Everything tuned per claim</h2>
          <p class="lcp-section-sub">Inspect boundary limits, protection toggles, and priority checks directly.</p>
        </div>

        <div class="lcp-tray" role="tablist" aria-label="System highlights">
          <button
            v-for="(item, i) in switchTabs"
            :key="item.id"
            type="button"
            role="tab"
            :data-tab="item.id"
            :id="'feat-tab-' + item.id"
            class="lcp-tray__key"
            :aria-selected="featureTab === item.id"
            :aria-controls="'feat-panel-' + item.id"
            :tabindex="featureTab === item.id ? 0 : -1"
            @click="featureTab = item.id"
            @keydown="onTabKey($event, switchTabs.map(t => t.id), (v) => featureTab = v)"
          ><span class="lcp-tray__num">{{ i + 1 }}</span>{{ item.title }}</button>
        </div>

        <div
          v-for="item in switchTabs"
          v-show="featureTab === item.id"
          :key="'panel-' + item.id"
          role="tabpanel"
          :id="'feat-panel-' + item.id"
          :aria-labelledby="'feat-tab-' + item.id"
          class="lcp-cut lcp-graphite lcp-feature"
        >
          <div class="lcp-feature__head">
            <span class="lcp-feature__file">{{ item.label }}</span>
          </div>
          <div class="lcp-feature__body">
            <p class="lcp-feature__desc">{{ item.desc }}</p>
            <pre class="lcp-code"><template v-for="(line, i) in item.lines" :key="i"><span :class="i === 0 ? 'lcp-code__hi' : ''">{{ line }}</span>{{ '\n' }}</template></pre>
          </div>
          <div class="lcp-feature__foot">
            <a class="key key--dark" :href="withBase('/CONFIGURATION')">Configuration</a>
          </div>
        </div>
      </div>
    </section>

    <section class="lcp-band lcp-band--tinted" aria-labelledby="lcp-trace">
      <div class="lcp-container">
        <div class="lcp-section-head">
          <h2 id="lcp-trace" class="lcp-section-title">Permission trace</h2>
          <p class="lcp-section-sub">Who asks on the left, what the resolver answers on the right.</p>
        </div>

        <div class="lcp-map" role="table" aria-label="Permission trace from player to verdict">
          <div class="lcp-map__cap lcp-map__cap--l" role="columnheader">Player</div>
          <div class="lcp-map__cap lcp-map__cap--r" role="columnheader">Verdict</div>
          <div v-for="(row, i) in trace" :key="row.who" class="lcp-map__row" role="row" :style="{ '--i': i }">
            <span class="lcp-map__who" role="cell">{{ row.who }}</span>
            <span class="lcp-map__wire" aria-hidden="true"></span>
            <span class="lcp-map__verdict" :class="{ 'is-allow': row.allow }" role="cell">{{ row.verdict }}</span>
          </div>
        </div>
      </div>
    </section>

    <section class="lcp-band" aria-labelledby="lcp-commands">
      <div class="lcp-container">
        <div class="lcp-section-head">
          <h2 id="lcp-commands" class="lcp-section-title">Commands players reach first</h2>
          <p class="lcp-section-sub">Paper Brigadier commands with optional LuckPerms scoping.</p>
        </div>

        <div class="lcp-table-wrap">
          <table class="lcp-table">
            <thead>
              <tr>
                <th scope="col">Command</th>
                <th scope="col">Area</th>
                <th scope="col">Behavior</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="row in commandRows" :key="row.cmd" :class="{ 'is-highlight': row.highlight }">
                <td data-label="Command" class="lcp-mono">{{ row.cmd }}</td>
                <td data-label="Area">{{ row.scope }}</td>
                <td data-label="Behavior">{{ row.note }}</td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </section>

    <section class="lcp-band lcp-band--tinted" aria-labelledby="lcp-api">
      <div class="lcp-container lcp-split">
        <div class="lcp-split__copy">
          <h2 id="lcp-api" class="lcp-section-title">Public Java API and events</h2>
          <p>
            Query claim locations, read profile flags, transfer ownership, or listen to claim and warp lifecycle events from external plugins and economy addons.
          </p>
          <p class="lcp-split__req">Runs on Paper or Folia 1.21.6+ with Java 25.</p>
          <div class="lcp-actions">
            <a class="key key--primary" :href="withBase('/guide/installation')">Install plugin</a>
            <a class="key" :href="withBase('/guide/api')">Java API docs</a>
          </div>
        </div>

        <div class="lcp-cut lcp-graphite lcp-feature">
          <div class="lcp-feature__head">
            <span class="lcp-feature__file">LandClaimAPI.java / example</span>
          </div>
          <pre class="lcp-code lcp-feature__body"><template v-for="(line, i) in apiLines" :key="i"><span :class="i < 2 ? 'lcp-code__hi' : ''">{{ line }}</span>{{ '\n' }}</template></pre>
        </div>
      </div>
    </section>

    <footer class="lcp-foot">
      <div class="lcp-container lcp-foot__grid">
        <div class="lcp-foot__mark">
          <span class="lcp-foot__name">LandClaimPlugin</span>
          <p>Released under the MIT License.</p>
          <p>AyoSynk / LandClaimPlugin</p>
        </div>
        <nav v-for="col in footerCols" :key="col.title" class="lcp-foot__col" :aria-label="col.title">
          <h2 class="lcp-foot__title">{{ col.title }}</h2>
          <ul>
            <li v-for="l in col.links" :key="l.text">
              <a v-if="l.link" :href="withBase(l.link)">{{ l.text }}</a>
              <a v-else :href="l.href" target="_blank" rel="noreferrer">{{ l.text }}</a>
            </li>
          </ul>
        </nav>
      </div>
    </footer>
  </div>
</template>
