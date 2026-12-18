<script setup>
import { onMounted, onBeforeUnmount, ref } from 'vue'

// A chunk map drawn in characters on the Cobalt 8x16 cell: unclaimed wilderness
// as drifting noise on the left, resolved claims as solid chunk blocks on the right.
// One chunk = 2 cells wide x 1 cell tall (16 x 16 px on screen).
const canvas = ref(null)
let raf = 0
let io = null
let ro = null
let visible = true
let pointer = null
let last = 0

const RAMP = ' ..::-'
const CW = 8
const CH = 16

// Claims in chunk coordinates relative to the field's right edge (negative x).
// kind: own (claim you stand in), ally (allied claim), admin (server spawn).
const CLAIMS = [
  { kind: 'own', cells: rect(-30, 6, 9, 6).concat(rect(-24, 12, 4, 4)) },
  { kind: 'ally', cells: rect(-18, 3, 7, 5) },
  { kind: 'admin', cells: rect(-14, 15, 10, 7) },
  { kind: 'own', cells: rect(-36, 18, 5, 3) }
]

function rect(x, y, w, h) {
  const out = []
  for (let i = 0; i < w; i++) for (let j = 0; j < h; j++) out.push([x + i, y + j])
  return out
}

function hash(x, y) {
  let h = x * 374761393 + y * 668265263
  h = (h ^ (h >>> 13)) * 1274126177
  return ((h ^ (h >>> 16)) >>> 0) / 4294967295
}

function noise(x, y) {
  const xi = Math.floor(x), yi = Math.floor(y)
  const xf = x - xi, yf = y - yi
  const s = (t) => t * t * (3 - 2 * t)
  const a = hash(xi, yi), b = hash(xi + 1, yi), c = hash(xi, yi + 1), d = hash(xi + 1, yi + 1)
  return a + (b - a) * s(xf) + (c - a) * s(yf) + (a - b - c + d) * s(xf) * s(yf)
}

function readColors(el) {
  const cs = getComputedStyle(el)
  const v = (n) => cs.getPropertyValue(n).trim()
  return {
    g: [v('--color-glyph-1'), v('--color-glyph-2'), v('--color-glyph-3'), v('--color-glyph-4')],
    deep: v('--color-accent-deep'),
    accent: v('--color-accent'),
    font: v('--font-outlier')
  }
}

onMounted(() => {
  const el = canvas.value
  if (!el) return
  const ctx = el.getContext('2d')
  const reduce = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  let colors = readColors(el)
  let cols = 0, rows = 0, dpr = 1, owned = new Map()

  function layout() {
    const r = el.getBoundingClientRect()
    dpr = Math.min(window.devicePixelRatio || 1, 2)
    cols = Math.ceil(r.width / CW)
    rows = Math.ceil(r.height / CH)
    el.width = Math.round(r.width * dpr)
    el.height = Math.round(r.height * dpr)
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
    ctx.font = `13px ${colors.font}`
    ctx.textBaseline = 'middle'
    owned = new Map()
    const chunkCols = Math.floor(cols / 2)
    for (const claim of CLAIMS) {
      for (const [cx, cy] of claim.cells) {
        const x = chunkCols + cx
        if (x < 0 || cy >= rows) continue
        owned.set(x + ',' + cy, claim.kind)
      }
    }
  }

  function kindAt(chunkX, y) {
    return owned.get(chunkX + ',' + y)
  }

  function draw(t) {
    const w = el.width / dpr, h = el.height / dpr
    ctx.clearRect(0, 0, w, h)
    for (let y = 0; y < rows; y++) {
      for (let x = 0; x < cols; x++) {
        const chunkX = x >> 1
        const kind = kindAt(chunkX, y)
        const px = x * CW, py = y * CH + CH / 2
        let lens = 0
        if (pointer) {
          const dx = (px - pointer.x) / 96, dy = (py - pointer.y) / 96
          lens = Math.max(0, 1 - Math.sqrt(dx * dx + dy * dy))
        }
        if (kind) {
          // Border chunks of a claim draw as walls, the inside as dense fill.
          const edge = !kindAt(chunkX - 1, y) || !kindAt(chunkX + 1, y) || !kindAt(chunkX, y - 1) || !kindAt(chunkX, y + 1)
          let ch, col
          if (kind === 'ally') { ch = edge ? '+' : (x & 1 ? '+' : ' '); col = colors.g[2] }
          else if (kind === 'admin') { ch = edge ? '=' : (x & 1 ? ' ' : '/'); col = edge ? colors.g[3] : colors.g[2] }
          else { ch = edge ? '#' : (x & 1 ? ']' : '['); col = edge ? colors.deep : colors.g[3] }
          if (lens > 0.35) col = colors.accent
          ctx.fillStyle = col
          ctx.fillText(ch, px, py)
          continue
        }
        // Wilderness: noise that fades out toward the text column on the left
        // and thins out near claims, so no type sits on dense cells.
        const fx = x / cols
        const fade = Math.min(1, Math.max(0, (fx - 0.36) / 0.3))
        const raw = noise(x * 0.11 + t * 0.00012, y * 0.22 - t * 0.00006)
        // Only the upper half of the noise draws, so the ground stays sparse.
        let n = Math.max(0, raw - 0.45) / 0.55 * fade
        n = Math.min(1, n + lens * 0.5 * fade)
        const idx = Math.floor(n * (RAMP.length - 1))
        if (idx <= 0) continue
        ctx.fillStyle = colors.g[n > 0.7 ? 1 : 0]
        ctx.fillText(RAMP[idx], px, py)
      }
    }
  }

  function frame(now) {
    raf = 0
    if (!visible) return
    if (now - last >= 33) { last = now; draw(now) }
    raf = requestAnimationFrame(frame)
  }

  function start() {
    if (reduce) { draw(0); return }
    if (!raf) raf = requestAnimationFrame(frame)
  }

  layout()
  draw(0)
  el.dataset.live = 'true'

  ro = new ResizeObserver(() => { layout(); draw(last) })
  ro.observe(el)
  io = new IntersectionObserver(([entry]) => {
    visible = entry.isIntersecting
    if (visible) start()
  })
  io.observe(el)

  if (!reduce) {
    const host = el.parentElement
    host.addEventListener('pointermove', (e) => {
      const r = el.getBoundingClientRect()
      pointer = { x: e.clientX - r.left, y: e.clientY - r.top }
    })
    host.addEventListener('pointerleave', () => { pointer = null })
  }
  start()
})

onBeforeUnmount(() => {
  if (raf) cancelAnimationFrame(raf)
  io?.disconnect()
  ro?.disconnect()
})
</script>

<template>
  <canvas ref="canvas" class="lcp-field" aria-hidden="true"></canvas>
</template>
