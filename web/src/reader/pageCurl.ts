// The page curl: where a turning page folds, and the back of it as it curls over. The page lifts at a point on its
// outer edge, which sweeps across to the far side of the spine, drawn in towards the middle of the page as it goes;
// the page folds along the line halfway between where that point was and where it is, and the part beyond the fold
// lies over the rest of the page, back side up. Lifted at a corner, the fold runs at a slant; from the middle, straight.

export interface Point {
  x: number
  y: number
}

/**
 * The turning page and the box it's pictured in (the frames' box), in its pixels, with the page as it'd be read left to
 * right: a book read right to left is mirrored before and after (see `mirror`).
 */
export interface CurlLayout {
  /** The frames' box. */
  width: number
  height: number
  /** The page that turns: its left edge is the spine (the left of the page, or the middle of two side by side). */
  left: number
  right: number
  top: number
  bottom: number
  /** How far down its outer edge the page is lifted, from where it was clicked: at a corner, or straight from the middle. */
  grab: number
}

/** The page curled `progress` of the way over (0 flat, 1 turned): what of it's still flat, what's lifted, and its back. */
export interface Curl {
  /** Where the page folds: a point on the line, and the way across it towards the corner (a unit vector). */
  fold: Point
  normal: Point
  /** The part of the page beyond the fold, lifted off what's under it. */
  lifted: Point[]
  /** The lifted part, folded over: the back of the page. */
  back: Point[]
  /** How far the back reaches from the fold. */
  depth: number
}

/** How far the lifted point is drawn in towards the middle of the page halfway over, of how far it is from it. */
const BEND = 0.56

export function curlAt(layout: CurlLayout, progress: number): Curl | null {
  const { left, right, top, bottom } = layout
  const grab = Math.min(bottom, Math.max(top, layout.grab))
  const from = { x: right, y: grab }
  // It lands the far side of the spine, drawn in towards the middle as it goes and back out as it lands.
  let to = {
    x: right + (2 * left - right - right) * progress,
    y: grab + ((top + bottom) / 2 - grab) * BEND * Math.sin(Math.PI * progress),
  }
  // The page stays fixed at the spine, as paper doesn't stretch: the lifted point can come no nearer the far side than
  // it started from either end of the spine, which keeps the whole spine on the flat side of the fold.
  for (const end of [{ x: left, y: top }, { x: left, y: bottom }, { x: left, y: top }]) {
    to = within(to, end, Math.hypot(from.x - end.x, from.y - end.y))
  }
  const dx = from.x - to.x
  const dy = from.y - to.y
  const length = Math.hypot(dx, dy)
  if (length < 0.5) return null
  const normal = { x: dx / length, y: dy / length }
  const fold = { x: (from.x + to.x) / 2, y: (from.y + to.y) / 2 }
  const beyond = (p: Point) => (p.x - fold.x) * normal.x + (p.y - fold.y) * normal.y
  const lifted = clip(
    [
      { x: left, y: top },
      { x: right, y: top },
      { x: right, y: bottom },
      { x: left, y: bottom },
    ],
    beyond,
  )
  if (lifted.length < 3) return null
  const back = lifted.map((p) => {
    const d = beyond(p)
    return { x: p.x - 2 * d * normal.x, y: p.y - 2 * d * normal.y }
  })
  return { fold, normal, lifted, back, depth: Math.max(...lifted.map(beyond)) }
}

/** The point, moved straight towards `centre` if it's further than `radius` from it. */
function within(point: Point, centre: Point, radius: number): Point {
  const d = Math.hypot(point.x - centre.x, point.y - centre.y)
  if (d <= radius || d === 0) return point
  return { x: centre.x + ((point.x - centre.x) * radius) / d, y: centre.y + ((point.y - centre.y) * radius) / d }
}

/** The part of the polygon where `side` isn't negative (Sutherland–Hodgman, against one line). */
function clip(polygon: Point[], side: (p: Point) => number): Point[] {
  const out: Point[] = []
  polygon.forEach((p, i) => {
    const q = polygon[(i + 1) % polygon.length]
    const sp = side(p)
    const sq = side(q)
    if (sp >= 0) out.push(p)
    if (sp >= 0 !== sq >= 0) {
      const t = sp / (sp - sq)
      out.push({ x: p.x + (q.x - p.x) * t, y: p.y + (q.y - p.y) * t })
    }
  })
  return out
}

/** The curl for a book read right to left: the same, mirrored in the frames' box. */
export function mirror(curl: Curl, width: number): Curl {
  const flip = (p: Point) => ({ x: width - p.x, y: p.y })
  return {
    fold: flip(curl.fold),
    normal: { x: -curl.normal.x, y: curl.normal.y },
    lifted: curl.lifted.map(flip),
    back: curl.back.map(flip),
    depth: curl.depth,
  }
}

/**
 * What of the turning page's picture shows (a clip-path): all of its box but the lifted part, which shows the page under
 * it. Where the page lands on another (`lands`, with two side by side), not under its back either: that's where the
 * page it lands as shows, as the back fades into it.
 */
export function clipPath(curl: Curl | null, width: number, height: number, lands: boolean): string {
  if (!curl) return 'none'
  const shape = (points: Point[]) => `M${points.map((p) => `${round(p.x)},${round(p.y)}`).join('L')}Z`
  return `path(evenodd, "M0,0H${round(width)}V${round(height)}H0Z${shape(curl.lifted)}${lands ? shape(curl.back) : ''}")`
}

const round = (n: number) => Math.round(n * 10) / 10

/**
 * Where the page printed on the back goes (see pageBack.ts), in the box of the turning page (`page`, in the frames'
 * box): as it lies once turned over, mirrored across the spine (the middle of the two pages), then folded over with the
 * page, so its words read the right way round, at the fold's slant. A CSS transform (from the box's top left), and the
 * clip-path that keeps it to the back of the page.
 */
export function backPlacement(curl: Curl, page: { left: number; top: number; width: number }) {
  const { x: nx, y: ny } = curl.normal
  const fold = { x: curl.fold.x - page.left, y: curl.fold.y - page.top }
  // Folding over is reflecting in the fold: I - 2nn', moved by 2(fold . n)n. Mirroring is x -> width - x.
  const along = 2 * (fold.x * nx + fold.y * ny)
  const r00 = 1 - 2 * nx * nx
  const r01 = -2 * nx * ny
  const r11 = 1 - 2 * ny * ny
  const transform = `matrix(${-r00}, ${-r01}, ${r01}, ${r11}, ${r00 * page.width + along * nx}, ${r01 * page.width + along * ny})`
  const clip = `polygon(${curl.lifted.map((p) => `${round(page.width - (p.x - page.left))}px ${round(p.y - page.top)}px`).join(', ')})`
  return { transform, clip }
}

/**
 * Draws the curl onto the canvas over the book (`offset` from the frames' box to the canvas), `opacity` of the way in:
 * the shadow the lifted page casts on the page under it, deepest at the fold; the shadow its back casts on the page it
 * lies over; the back: solid `paper`, unless a page is `printed` on it under the canvas (see pageBack.ts), darker
 * into the fold and lighter where it curls up to it; and a fine edge round it, in the `ink`'s colour.
 */
export function drawCurl(
  context: CanvasRenderingContext2D,
  curl: Curl,
  offset: Point,
  opacity: number,
  paper: string,
  ink: string,
  printed: boolean,
) {
  const at = (p: Point) => ({ x: p.x + offset.x, y: p.y + offset.y })
  const fold = at(curl.fold)
  const { normal, depth } = curl
  const trace = (points: Point[]) => {
    points.map(at).forEach((p, i) => (i === 0 ? context.moveTo(p.x, p.y) : context.lineTo(p.x, p.y)))
    context.closePath()
  }
  /** A gradient from the fold, `towards` the corner (1) or away from it (-1), its stops at distances in pixels. */
  const gradient = (towards: number, stops: [number, string][]) => {
    const reach = Math.max(1, ...stops.map(([d]) => d))
    const g = context.createLinearGradient(fold.x, fold.y, fold.x + normal.x * towards * reach, fold.y + normal.y * towards * reach)
    for (const [d, colour] of stops) g.addColorStop(Math.min(1, d / reach), colour)
    return g
  }

  context.save()
  context.globalAlpha = opacity
  // The page under the lifted part, in its shadow near the fold.
  context.beginPath()
  trace(curl.lifted)
  context.fillStyle = gradient(1, [
    [0, 'rgb(0 0 0 / 0.16)'],
    [Math.min(40, depth), 'rgb(0 0 0 / 0)'],
  ])
  context.fill()

  // The back's shadow, only around it, falling away from the fold: layers of the back a little bigger each time, which
  // the browser draws far quicker than a blurred shadow.
  context.save()
  context.beginPath()
  context.rect(-1e5, -1e5, 2e5, 2e5)
  trace(curl.back)
  context.clip('evenodd')
  for (const [spread, alpha] of SHADOW_LAYERS) {
    context.beginPath()
    trace(grown(curl.back, spread, { x: -normal.x * spread * 0.5, y: -normal.y * spread * 0.5 }))
    context.fillStyle = `rgb(0 0 0 / ${alpha})`
    context.fill()
  }
  context.restore()

  // The back, shaded: deep in the fold, then lying flat.
  context.beginPath()
  trace(curl.back)
  if (!printed) {
    context.fillStyle = paper
    context.fill()
  }
  // Never lighter than the paper: a light band reads as see-through, along the spine as the page lands.
  context.fillStyle = gradient(-1, [
    [0, 'rgb(0 0 0 / 0.12)'],
    [Math.min(6, depth * 0.1), 'rgb(0 0 0 / 0.04)'],
    [Math.min(30, depth * 0.4), 'rgb(0 0 0 / 0)'],
    [Math.max(1, depth), 'rgb(0 0 0 / 0.03)'],
  ])
  context.fill()

  // A fine edge round the turning page, so it stands out from the page it lies over (the same paper), on a dark
  // theme too, where its shadow hardly shows.
  context.globalAlpha = opacity * EDGE_ALPHA
  context.strokeStyle = ink
  context.lineWidth = 1
  context.lineJoin = 'round'
  context.stroke()
  context.restore()
}

/** How strongly the turning page's edge shows. */
const EDGE_ALPHA = 0.28

/** The back's shadow: how far out each layer reaches (pixels), and how dark it is. */
const SHADOW_LAYERS: [number, number][] = [
  [3, 0.06],
  [8, 0.045],
  [15, 0.03],
  [24, 0.02],
]

/** The polygon grown by `by` pixels out from its middle, and moved by `shift`. */
function grown(points: Point[], by: number, shift: Point): Point[] {
  const middle = { x: points.reduce((a, p) => a + p.x, 0) / points.length, y: points.reduce((a, p) => a + p.y, 0) / points.length }
  return points.map((p) => {
    const d = Math.hypot(p.x - middle.x, p.y - middle.y) || 1
    return { x: p.x + ((p.x - middle.x) / d) * by + shift.x, y: p.y + ((p.y - middle.y) / d) * by + shift.y }
  })
}
