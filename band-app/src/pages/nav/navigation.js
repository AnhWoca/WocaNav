import { createMap } from './map'

const arrows = [
  'straight', 'left', 'right', 'slight-left', 'slight-right', 'u-turn', 'roundabout', 'arrive'
]

function label(value) {
  return typeof value === 'string' || typeof value === 'number' ? String(value) : ''
}

function badge(value, minimum) {
  return typeof value === 'number' && value >= minimum && value <= 999
    ? String(Math.round(value)) : ''
}

function camera(cam) {
  if (!cam || typeof cam.d !== 'number' || !isFinite(cam.d) || cam.d < 0) return null
  const tenths = Math.round(cam.d / 100)
  return {
    distance: cam.d < 1000 ? Math.round(cam.d) + ' m'
      : Math.floor(tenths / 10) + ',' + (tenths % 10) + ' km',
    near: cam.d < 150
  }
}

const hazards = ['light', 'rail', 'bump']

// One badge: a railway crossing within 300 m first, otherwise whichever is nearer.
function warning(cam, hz) {
  const c = camera(cam)
  const h = hz && hazards.indexOf(hz.k) >= 0 ? camera({ d: hz.d }) : null
  const rail = h && hz.k === 'rail' && hz.d <= 300
  if (c && !rail && (!h || cam.d <= hz.d)) return { icon: '/common/cam-cctv.png', distance: c.distance, danger: c.near }
  if (!h) return null
  return { icon: '/common/hzw-' + hz.k + '.png', distance: h.distance, danger: hz.k === 'rail' }
}

// Each update replaces the whole display, including optional fields.
function snapshot(msg) {
  const dist = label(msg.dist)
  const drive = msg.t === 'drive'
  const limit = badge(msg.limit, 1)
  const threeDigits = limit.length === 3
  const remain = label(msg.remain).trim()
  const eta = label(msg.eta).trim()
  const factor = [1, 1.12, 0.85][msg.size] || 1
  const fontSize = dist.length <= 3 ? 45 : dist.length === 4 ? 37 : dist.length === 5 ? 30 : 24
  return {
    drive,
    flip: msg.hand === 1,
    clock: msg.info === 1 ? eta : msg.info === 2 ? remain : '',
    streetSize: Math.round(22 * factor),
    theme: msg.theme === 'dark' ? 'dark' : 'light',
    puck: msg.puck === 'dot' || msg.puck === 'bike' || msg.puck === 'car'
      ? '/common/position-' + msg.puck + '.png' : '/common/position-up.png',
    cam: camera(msg.cam),
    warn: warning(msg.cam, msg.hz),
    est: msg.est === true,
    over: msg.over === true,
    icon: arrows.indexOf(msg.arrow) >= 0 ? '/common/' + msg.arrow + '.png' : '',
    dist,
    unit: label(msg.unit),
    street: label(msg.street),
    summary: remain && eta ? remain + ' · ' + eta : remain || eta,
    limit,
    limitSize: threeDigits ? (msg.est === true ? 17 : 21) : 27,
    speed: badge(msg.speed, 0),
    fontSize: Math.round(fontSize * factor)
  }
}

function twoDigits(n) {
  return n < 10 ? '0' + n : String(n)
}

export function listen(connect, brightness, vibrator, file, page) {
  let pendingAck = null
  const map = createMap(file, (uri, timing) => {
    page.mapUri = uri
    pendingAck = timing ? {
      t: 'ack', id: timing.id, ms: Date.now() - timing.start, rx: timing.rx, wr: timing.wr
    } : null
    acknowledge()
  })
  let visible = false
  let active = false
  let awake = false
  let greeted = false
  let disposed = false
  let timer = null
  let clockTimer = null

  // Only the latest map can become visible after onShow or the first nav/drive.
  function acknowledge() {
    if (!pendingAck || !visible || !active || !page.mapUri) return
    const data = pendingAck
    pendingAck = null
    try {
      connect.send({ data, fail: () => {} })
    } catch (e) {
      // Ignore synchronous send errors too. Acks are never retried.
    }
  }

  function tick() {
    const now = new Date()
    page.time = twoDigits(now.getHours()) + ':' + twoDigits(now.getMinutes())
    clockTimer = setTimeout(tick, 60000 - now.getSeconds() * 1000 - now.getMilliseconds())
  }

  function updateScreen() {
    const keep = visible && active
    if (keep) acknowledge()
    if (keep && clockTimer === null) tick()
    if (!keep && clockTimer !== null) {
      clearTimeout(clockTimer)
      clockTimer = null
    }
    if (keep === awake || !brightness || !brightness.setKeepScreenOn) return
    awake = keep
    brightness.setKeepScreenOn({
      keepScreenOn: keep,
      fail: (data, code) => {
        if (awake === keep) awake = !keep
        console.warn('Screen request failed', code)
      }
    })
  }

  // Độ sáng: brightness.setMode/setValue rebooted the Band 10 (0.5.14, 2026-12-20).
  // Left as a no-op until a safe API is found; the band keeps its own brightness.
  function applyLight() {}

  function cancelPulse() {
    if (timer !== null) clearTimeout(timer)
    timer = null
  }

  // 1–2 pulses are spaced for a turn; 3 is a quick triple buzz for urgent warnings.
  function pulse(count, gap) {
    if (!vibrator || !vibrator.vibrate) return
    cancelPulse()
    const wait = gap || (count >= 3 ? 200 : 350)
    vibrator.vibrate({ mode: 'short' })
    if (count > 1) timer = setTimeout(() => pulse(count - 1, wait), wait)
  }

  function idle() {
    active = false
    cancelPulse()
    page.nav = null
    map.reset(disposed)
    updateScreen()
    applyLight(0)
  }

  function receive(event) {
    const arrived = Date.now()
    const raw = typeof event === 'string' ? event : event && event.data
    if (typeof raw !== 'string') return
    let msg
    try {
      msg = JSON.parse(raw)
    } catch (e) {
      return
    }
    if (!msg) return
    if (msg.t === 'img') {
      map.push(msg, arrived)
      return
    }
    if (msg.t === 'idle') {
      idle()
      applyLight(0)
    } else if (msg.t === 'nav' || msg.t === 'drive') {
      active = true
      page.nav = snapshot(msg)
      updateScreen()
      applyLight(msg.light)
    } else {
      return
    }
    if (msg.vibrate >= 1 && msg.vibrate <= 3) pulse(msg.vibrate)
  }

  // onopen and getReadyState can report the same initial connection.
  function hello() {
    if (greeted || disposed) return
    greeted = true
    connect.send({
      data: { t: 'hello', v: '0.5.14' },
      fail: (data, code) => {
        greeted = false
        console.warn('WocaNav hello failed', code)
      }
    })
  }

  connect.onmessage = receive
  connect.onopen = hello
  connect.onclose = () => {
    greeted = false
    idle()
  }
  connect.getReadyState({
    success: result => {
      if (result.status === 1) hello()
    },
    fail: (data, code) => console.warn('Interconnect unavailable', code)
  })

  return {
    setVisible(value) {
      visible = value
      if (visible) map.resume()
      if (!visible) cancelPulse()
      updateScreen()
    },
    destroy() {
      disposed = true
      visible = false
      idle()
      active = false
      applyLight(0)
      connect.onmessage = null
      connect.onopen = null
      connect.onclose = null
    }
  }
}
