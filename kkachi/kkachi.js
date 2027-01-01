// The magpie. On the home page, a fast enough burst of clicks sends it off to /kkachi/.
(() => {
  const NS = 'http://www.w3.org/2000/svg'
  const calm = matchMedia('(prefers-reduced-motion: reduce)').matches
  const wing = (far) => `<g data-wing transform="translate(${far ? '-12 -30' : '2 -27'}) scale(1.3)" visibility="hidden"><g><path fill="${far ? '#0e1822' : '#16202c'}" d="M-16 4C-22-34 4-76 48-102 47-90 56-88 50-77 60-74 58-62 51-55 55-46 46-34 38-29 38-17 28-4 14 10z"/><path fill="${far ? '#c9dfea' : '#fff'}" d="M8-22C12-50 26-72 43-86 42-76 48-74 43-66 49-62 47-53 41-47 42-38 32-28 22-22z"/><path fill="#2f759f" d="M-12 4C-10-14 0-26 12-30 20-26 26-24 32-25 26-12 20-2 14 8z"/></g></g>`
  const bird = `<g data-body>${wing(true)}
<path fill="#173a5c" d="M22-26L128-4 124 8 14-2z"/><path fill="#16202c" d="M-58-62C-50-84-22-82-14-62-2-52 30-34 34-16 20 4-30 8-44-22-48-34-46-44-50-52L-76-54z"/>
<path fill="#fff" d="M-42-28C-26-22-8-16 10 0-12 8-36 2-42-28z"/><path data-folded fill="#fff" d="M-18-46C0-44 18-34 24-22 8-22-10-30-18-46z"/><path data-folded fill="#2f759f" d="M-4-26C14-20 34-16 62-14L30-2C14-4 2-12-4-26z"/>
<circle cx="-44" cy="-64" r="3" fill="#fff"/><path data-legs d="M-12 2V14M2 2V16" stroke="#16202c" stroke-width="4"/>${wing(false)}</g>`

  const pose = (root, flying) => {
    root.querySelectorAll('[data-wing]').forEach(w => w.setAttribute('visibility', flying ? 'visible' : 'hidden'))
    root.querySelectorAll('[data-folded]').forEach(w => w.setAttribute('visibility', flying ? 'hidden' : 'visible'))
  }
  const beat = (root, duration, iterations) => [...root.querySelectorAll('[data-wing]>g')].map(w => w.animate(
    [{ transform: 'scaleY(.5)' }, { transform: 'scaleY(1)', offset: .35 }, { transform: 'scaleY(-.55)', offset: .8 }, { transform: 'scaleY(.5)' }],
    { duration, iterations, easing: 'linear' }))

  // A loose magpie in page coordinates. Its feet stand at y = 16 in drawing units.
  const loose = (scale) => {
    const svg = document.createElementNS(NS, 'svg')
    svg.setAttribute('viewBox', '-140 -140 290 200')
    svg.setAttribute('aria-hidden', 'true')
    svg.style.cssText = `position:fixed;left:0;top:0;width:${290 * scale}px;height:${200 * scale}px;margin:${-140 * scale}px 0 0 ${-140 * scale}px;overflow:visible;pointer-events:none;z-index:100`
    svg.innerHTML = bird
    return svg
  }
  // Flies along a quadratic curve. Points are [x, y] of the drawing's origin in the viewport.
  const fly = (svg, [x0, y0], [cx, cy], [x1, y1], duration, ease, tilt) => {
    pose(svg, true)
    svg.querySelector('[data-legs]').setAttribute('visibility', 'hidden')
    const wings = beat(svg, 190, Infinity)
    const frames = Array.from({ length: 25 }, (_, i) => {
      const t = i / 24, u = 1 - t
      return { transform: `translate(${u * u * x0 + 2 * u * t * cx + t * t * x1}px,${u * u * y0 + 2 * u * t * cy + t * t * y1}px) rotate(${tilt(t)}deg)` }
    })
    svg.style.transformOrigin = '140px 140px'
    return svg.animate(frames, { duration, easing: ease, fill: 'forwards' }).finished.then(() => wings.forEach(w => w.cancel()))
  }

  // Burst strength. Each gap under 400 ms adds to it, shorter gaps add more, and it leaks with time.
  // Clicks at a walking pace never add up, and any longer pause starts over.
  const FULL = 11
  const meter = () => {
    let last = -Infinity, value = 0
    return now => {
      const gap = now - last
      last = now
      value = gap > 400 ? 0 : Math.max(0, value + Math.min(1.2, (400 - gap) / 200) - gap * .0012)
      return value
    }
  }

  window.Kkachi = { bird, pose, beat, loose, fly, calm, meter, FULL }

  const perch = document.querySelector('header #kkachi')
  if (!perch) return
  const click = meter()
  let leaving = false, settle

  const setup = () => {
    perch.innerHTML = bird + '<path data-hit d="M-84-92H132V24H-84z" fill="transparent" style="touch-action:manipulation;-webkit-tap-highlight-color:transparent"/>'
    perch.querySelector('[data-hit]').addEventListener('mousedown', e => e.preventDefault())
    perch.querySelector('[data-hit]').addEventListener('pointerdown', poke)
    leaving = false
  }

  const poke = (e) => {
    if (leaving || !e.isPrimary || e.button) return
    const power = click(e.timeStamp)
    if (power >= FULL) return leave()
    const heat = power / FULL
    if (heat > .3 && !document.querySelector('link[href="/kkachi/"]')) {
      document.head.append(Object.assign(document.createElement('link'), { rel: 'prefetch', href: '/kkachi/' }))
    }
    const body = perch.querySelector('[data-body]')
    if (!calm) {
      pose(perch, true)
      beat(perch, 300 - heat * 150, 1 + Math.round(heat * 3))
      const hop = 5 + heat * 26
      body.animate([{ transform: 'none' }, { transform: `translateY(${-hop}px) rotate(${heat * 7}deg)` }, { transform: 'none' }], { duration: 300, easing: 'ease-out' })
    }
    clearTimeout(settle)
    settle = setTimeout(() => pose(perch, false), 320)
  }

  const leave = async () => {
    leaving = true
    clearTimeout(settle)
    const m = perch.getScreenCTM(), x = m.e, y = m.f, scale = m.a
    const w = innerWidth, h = innerHeight
    const sheet = document.createElement('div')
    sheet.id = 'kkachi-sheet'
    sheet.style.cssText = 'position:fixed;inset:0;background:#f0712c;z-index:99'
    sessionStorage.setItem('kkachi', '1')
    if (calm) {
      document.body.append(sheet)
      await sheet.animate([{ opacity: 0 }, { opacity: 1 }], 250).finished
      return location.assign('/kkachi/')
    }
    const svg = loose(scale)
    svg.id = 'kkachi-loose'
    document.body.append(sheet, svg)
    perch.querySelector('[data-body]').setAttribute('visibility', 'hidden')
    pose(perch, false)
    perch.querySelectorAll('[data-body] [visibility]').forEach(n => n.setAttribute('visibility', 'hidden'))
    const r = Math.hypot(Math.max(x, w - x), Math.max(y, h - y)) + 20
    const at = `at ${x}px ${y}px`
    const spread = sheet.animate([{ clipPath: `circle(0px ${at})` }, { clipPath: `circle(${r}px ${at})` }],
      { duration: 900, delay: 180, easing: 'cubic-bezier(.6,0,.2,1)', fill: 'both' }).finished
    const flight = fly(svg, [x, y], [x - w * .12, y + 30 * scale], [Math.min(x - w * .5, -160 * scale), -160 * scale], 1250, 'cubic-bezier(.45,0,.75,.7)', t => 4 + t * 16)
    await Promise.all([spread, flight])
    location.assign('/kkachi/')
  }

  setup()
  // Back from /kkachi/ may restore this page exactly as it was left.
  addEventListener('pageshow', e => {
    if (!e.persisted) return
    document.querySelectorAll('#kkachi-sheet,#kkachi-loose').forEach(n => n.remove())
    setup()
  })
})()
