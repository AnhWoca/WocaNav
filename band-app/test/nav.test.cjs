const { test, before } = require('node:test')
const assert = require('node:assert/strict')
const fs = require('node:fs')
const vm = require('node:vm')
const { X509Certificate } = require('node:crypto')
const JSZip = require('jszip')
const manifest = require('../src/manifest.json')
const name = manifest.package + '.release.' + manifest.versionName + '.rpk'
const bytes = fs.readFileSync('dist/' + name)
let archive, source

before(async () => {
  archive = await JSZip.loadAsync(bytes, { checkCRC32: true })
  source = await archive.file('pages/nav/index.js').async('string')
})

test('release includes the expected manifest, certificate and all image resources', async () => {
  const packed = JSON.parse(await archive.file('manifest.json').async('string'))
  delete packed.packageInfo
  assert.deepEqual(packed, manifest)
  assert.equal(packed.package, 'com.wocami.wocanav')
  assert.equal(packed.versionName, '0.5.14')
  assert.equal(packed.versionCode, 19)
  assert.ok(archive.file('META-INF/CERT'))
  assert.ok(archive.file('app.js'))
  assert.ok(!Object.keys(archive.files).some(path => /\.pem$/.test(path)))
  const cert = fs.existsSync('sign/release/certificate.pem')
    ? 'sign/release/certificate.pem' : 'sign/certificate.pem'
  assert.ok(bytes.includes(new X509Certificate(fs.readFileSync(cert)).raw))
  for (const file of fs.readdirSync('src/common')) {
    assert.deepEqual(await archive.file('common/' + file).async('nodebuffer'),
      fs.readFileSync('src/common/' + file))
  }
})

// Run the page compiled by aiot-toolkit 2.0.5. Resolve only the bindings used by this page.
function mount(status = 1) {
  const sent = [], screen = [], pulses = []
  const timers = new Map()
  const writes = [], lists = [], deletes = [], logs = []
  let now = new Date(2026, 11, 20, 14, 38, 40).getTime()
  class Clock extends Date {
    constructor() { super(now) }
    static now() { return now }
  }
  const connect = {
    getReadyState: ({ success }) => success({ status }),
    send: ({ data }) => sent.push(JSON.stringify(data))
  }
  const modules = {
    '@app-module/system.file': {
      writeArrayBuffer: options => writes.push(options),
      list: options => lists.push(options),
      delete: options => deletes.push({ ...options, displayed: page.mapUri })
    },
    '@app-module/system.interconnect': { instance: () => connect },
    '@app-module/system.brightness': { setKeepScreenOn: o => screen.push(o.keepScreenOn) },
    '@app-module/system.vibrator': { vibrate: o => pulses.push(o.mode) }
  }
  const resolve = name => modules[name]
  const values = {}
  const styles = {}
  const aiot = {
    __ci__: (ctx, children) => ctx.__opts__.shown() ? children() : [],
    __ce__: (tag, ctx) => {
      const opts = ctx.__opts__
      const classes = typeof opts.classList === 'function' ? opts.classList() : opts.classList
      styles[classes[0]] = Object.assign({}, ...classes.map(name => rules[name]))
      const value = tag === 'image' ? opts.src : opts.value
      if (value !== undefined) {
        values[classes[0]] = typeof value === 'function' ? value() : value
      }
    }
  }
  const load = vm.runInNewContext(source.replace(/^export default /, '(') + ')',
    { $app_require$: resolve, aiot, Date: Clock,
      console: { log: (...args) => logs.push(args), warn: (...args) => logs.push(args) } })
  const app = {
    setTimeout: (cb, delay) => { timers.set(cb, now + delay); return cb },
    clearTimeout: cb => timers.delete(cb)
  }
  const bundle = {}, exports = {}
  load(app, {}, {}, bundle, {})
  bundle.entry(exports)
  const page = exports.default
  const rules = Object.fromEntries(page.style.map(([selectors, rule]) => [selectors[0][1], rule]))
  Object.assign(page, page.data)
  page.onInit()
  page.onShow()
  return {
    page, connect, sent, screen, pulses, styles, writes, lists, deletes, logs, timers,
    acks: () => sent.map(data => JSON.parse(data)).filter(msg => msg.t === 'ack'),
    message: msg => connect.onmessage({ data: JSON.stringify(msg) }),
    render() {
      for (const key of Object.keys(values)) delete values[key]
      for (const key of Object.keys(styles)) delete styles[key]
      page.template(page)
      return { ...values }
    },
    tick(ms = 350) {
      const end = now + ms
      while (timers.size) {
        const [cb, due] = [...timers].sort((a, b) => a[1] - b[1])[0]
        if (due > end) break
        now = due
        timers.delete(cb)
        cb()
      }
      now = end
    }
  }
}

const nav = { t: 'nav', arrow: 'left', dist: '120', unit: 'm', street: 'Lê Thánh Tôn',
  eta: '14:52', remain: '3,2 km', limit: 50, speed: 34, vibrate: 2 }

test('startup, UTF-8 guidance, two pulses, optional badges and idle', () => {
  const p = mount()
  p.connect.onopen()
  assert.deepEqual(p.sent, ['{"t":"hello","v":"0.5.14"}'])
  const idle = p.render()
  assert.equal(idle.prompt + ' ' + idle.hint, 'Mở WocaNav trên điện thoại để bắt đầu')
  p.message({ ...nav, future: 42 })
  const ui = p.render()
  assert.equal(ui.arrow, '/common/left.png')
  assert.equal(ui.number, '120')
  assert.equal(ui.unit, 'm')
  assert.equal(ui.street, 'Lê Thánh Tôn')
  assert.equal(ui.time, '14:38')
  assert.equal(ui.summary, '3,2 km · 14:52')
  assert.equal(ui['limit-value'], '50')
  assert.equal(ui['speed-value'], '34')
  assert.deepEqual(p.pulses, ['short'])
  p.tick()
  assert.deepEqual(p.pulses, ['short', 'short'])
  p.connect.onmessage({ data: '{' })
  p.message({ t: 'other' })
  assert.deepEqual(p.render(), ui)
  p.message({ t: 'nav', speed: 0, arrow: '../icon' })
  assert.equal(p.render()['speed-value'], '0')
  assert.equal(p.render()['limit-value'], undefined)
  assert.equal(p.render().arrow, undefined)
  p.message({ t: 'nav' })
  assert.equal(p.render()['speed-value'], undefined)
  p.connect.onmessage('{"t":"idle"}')
  assert.deepEqual(p.render(), idle)
  assert.deepEqual(p.screen, [true, false])
  p.page.onDestroy()
})

test('late connection, all maneuvers, visibility, disconnect and reconnect', () => {
  const p = mount(2)
  assert.equal(p.sent.length, 0)
  p.connect.onopen()
  for (const arrow of ['straight', 'left', 'right', 'slight-left', 'slight-right',
    'u-turn', 'roundabout', 'arrive']) {
    p.message({ t: 'nav', arrow })
    assert.equal(p.render().arrow, '/common/' + arrow + '.png')
    assert.ok(archive.file(p.render().arrow.slice(1)))
  }
  p.page.onHide()
  p.page.onShow()
  p.message(nav)
  p.connect.onclose()
  p.tick()
  assert.equal(p.pulses.length, 1)
  assert.equal(p.page.nav, null)
  p.connect.onopen()
  assert.equal(p.sent.length, 2)
  p.message(nav)
  p.page.onDestroy()
  p.tick()
  assert.equal(p.pulses.length, 2)
  assert.equal(p.connect.onmessage, null)
  assert.deepEqual(p.screen, [true, false, true, false, true, false])
})

test('drive replaces guidance, keeps the screen awake and handles zero or missing speed', () => {
  const p = mount()
  p.message({ ...nav, vibrate: 0, cam: { d: 350, limit: 50 } })
  p.message({ t: 'drive', speed: 0, limit: 50, est: true, over: false, cam: null, vibrate: 1 })
  assert.deepEqual(p.render(), {
    time: '14:38', position: '/common/position-up.png',
    'drive-value': '0', 'drive-unit': 'km/h', 'limit-value': '50', 'estimate-mark': '~'
  })
  assert.equal(p.styles['drive-speed'].backgroundColor, '#1677ec')
  assert.equal(p.styles.limit.backgroundImage, '/common/estimated.png')
  assert.ok(archive.file('common/estimated.png'))
  assert.deepEqual(p.screen, [true])
  assert.deepEqual(p.pulses, ['short'])
  p.page.onHide()
  p.page.onShow()
  p.message({ t: 'drive', speed: null, limit: null, est: true, over: true, cam: null })
  assert.deepEqual(p.render(), { time: '14:38', position: '/common/position-up.png' })
  p.message({ t: 'idle', vibrate: 2 })
  p.tick()
  assert.equal(p.render().prompt, 'Mở WocaNav')
  assert.deepEqual(p.pulses, ['short', 'short', 'short'])
  assert.deepEqual(p.screen, [true, false, true, false])
  p.page.onDestroy()
})

test('both active modes use the supplied estimate and overspeed flags and clear stale warnings', () => {
  const p = mount()
  for (const t of ['nav', 'drive']) {
    const speed = t === 'nav' ? 'speed' : 'drive-speed'
    p.message({ t, limit: 120, speed: 115, est: true, over: true })
    const warning = p.render()
    assert.equal(warning['limit-value'], '120')
    assert.equal(warning['estimate-mark'], '~')
    assert.equal(p.styles.limit.backgroundImage, '/common/estimated.png')
    assert.equal(p.styles[speed].backgroundColor, '#d51d32')
    assert.equal(p.styles[speed].animationName, 'pulse')
    p.message({ t, limit: 50, speed: 60 })
    assert.equal(p.render()['estimate-mark'], undefined)
    assert.equal(p.styles.limit.borderTopColor, '#eb3038')
    assert.equal(p.styles.limit.backgroundColor, '#ffffff')
    assert.equal(p.styles[speed].backgroundColor, '#1677ec')
    assert.equal(p.styles[speed].animationName, undefined)
    p.message({ t, speed: null, limit: null, est: true })
    assert.equal(p.render()['limit-value'], undefined)
    assert.equal(p.styles.limit, undefined)
    assert.equal(p.styles[speed], undefined)
  }
  p.page.onDestroy()
})

test('camera badge, separate road limit, strict 150 m threshold and invalid fields', () => {
  const p = mount()
  for (const [d, distance] of [[350, '350 m'], [999, '999 m'], [1000, '1,0 km'],
    [1200, '1,2 km'], [1250, '1,3 km'], [150, '150 m'], [149, '149 m'], [0, '0 m']]) {
    p.message({ t: 'drive', speed: 34, limit: null, cam: { d, limit: 50 } })
    const ui = p.render()
    assert.equal(ui['warn-icon'], '/common/cam-cctv.png')
    assert.ok(archive.file('common/cam-cctv.png'))
    assert.equal(ui['warn-distance'], distance)
    assert.equal(ui['limit-value'], undefined)
    assert.equal(p.styles.warn.backgroundColor, d < 150 ? '#d51d32' : 'rgba(24, 33, 49, 0.93)')
  }
  p.message({ ...nav, cam: { d: 350, limit: null }, vibrate: 0 })
  const ui = p.render()
  assert.equal(ui['warn-distance'], '350 m')
  assert.equal(ui['limit-value'], '50')
  assert.equal(ui.arrow, '/common/left.png')
  for (const cam of [null, undefined, {}, { d: null }, { d: -1 }, { d: '350' }]) {
    p.message({ t: 'nav', cam })
    assert.equal(p.render()['warn-icon'], undefined)
    assert.equal(p.styles.warn, undefined)
  }
  p.page.onDestroy()
})

test('drive pulses cancel on idle or disconnect, idle can issue its own pulse', () => {
  const p = mount()
  p.message({ t: 'drive', vibrate: 2 })
  p.message({ t: 'idle', vibrate: 1 })
  p.tick()
  assert.deepEqual(p.pulses, ['short', 'short'])
  p.message({ t: 'drive', vibrate: 2 })
  p.connect.onclose()
  p.tick()
  assert.equal(p.pulses.length, 3)
  assert.equal(p.render().prompt, 'Mở WocaNav')
  assert.deepEqual(p.screen, [true, false, true, false])
  p.page.onDestroy()
})

test('road hazards show icon and distance only, a camera takes priority', () => {
  const p = mount()
  p.message({ t: 'nav', arrow: 'left', dist: '200', unit: 'm', hz: { k: 'light', d: 120 } })
  assert.deepEqual({ ...p.page.nav.warn }, { icon: '/common/hzw-light.png', distance: '120 m', danger: false })
  for (const k of ['light', 'rail', 'bump']) assert.ok(archive.file('common/hzw-' + k + '.png'))
  p.message({ t: 'nav', hz: { k: 'rail', d: 300.4 } })
  assert.equal(p.page.nav.warn.distance, '300 m')
  assert.equal(p.page.nav.warn.danger, true)
  p.message({ t: 'nav', hz: { k: 'bump', d: 80 }, cam: { d: 200 } })
  assert.equal(p.page.nav.warn.icon, '/common/hzw-bump.png')
  p.message({ t: 'nav', hz: { k: 'light', d: 250 }, cam: { d: 200 } })
  assert.equal(p.page.nav.warn.icon, '/common/cam-cctv.png')
  p.message({ t: 'nav', hz: { k: 'rail', d: 280 }, cam: { d: 50 } })
  assert.equal(p.page.nav.warn.icon, '/common/hzw-rail.png')
  p.message({ t: 'nav', hz: { k: 'rail', d: 600 }, cam: { d: 500 } })
  assert.equal(p.page.nav.warn.icon, '/common/cam-cctv.png')
  p.message({ t: 'nav', hz: { k: 'other', d: 80 } })
  assert.equal(p.page.nav.warn, null)
  p.page.onDestroy()
})

test('display settings: hand flips, info swaps the clock, size scales text', () => {
  const p = mount()
  p.message({ t: 'nav', dist: '120', unit: 'm', street: 'QL.22', eta: '14:52', remain: '3,2 km', hand: 1, info: 1, size: 1 })
  assert.equal(p.page.nav.flip, true)
  assert.equal(p.page.nav.clock, '14:52')
  assert.equal(p.page.nav.fontSize, 50)
  assert.equal(p.page.nav.streetSize, 25)
  p.message({ t: 'nav', dist: '120', remain: '3,2 km', info: 2, size: 2 })
  assert.equal(p.page.nav.flip, false)
  assert.equal(p.page.nav.clock, '3,2 km')
  assert.equal(p.page.nav.fontSize, 38)
  p.message({ t: 'nav', dist: '120' })
  assert.equal(p.page.nav.clock, '')
  assert.equal(p.page.nav.fontSize, 45)
  p.page.onDestroy()
})

test('vibrate 3 gives a quick triple buzz, larger values are ignored', () => {
  const p = mount()
  p.message({ t: 'drive', vibrate: 3 })
  p.tick(); p.tick(); p.tick()
  assert.deepEqual(p.pulses, ['short', 'short', 'short'])
  p.message({ t: 'drive', vibrate: 4 })
  p.tick()
  assert.equal(p.pulses.length, 3)
  p.page.onDestroy()
})

test('nav and drive select a local puck on each update, independently of the turn arrow', async () => {
  const p = mount()
  for (const t of ['nav', 'drive']) {
    for (const [puck, file] of [
      ['arrow', 'position-up.png'], ['dot', 'position-dot.png'], ['bike', 'position-bike.png'],
      [undefined, 'position-up.png'], ['../icon', 'position-up.png'], ['car', 'position-car.png'], ['truck', 'position-up.png'],
      [null, 'position-up.png'], [['dot'], 'position-up.png']
    ]) {
      p.message({ t, puck, arrow: 'left' })
      const ui = p.render()
      assert.equal(ui.position, '/common/' + file)
      assert.equal(ui.arrow, t === 'nav' ? '/common/left.png' : undefined)
      const png = await archive.file(ui.position.slice(1)).async('nodebuffer')
      assert.equal(png.readUInt32BE(16), 64)
      assert.equal(png.readUInt32BE(20), 64)
    }
  }
  p.page.onDestroy()
})

test('guidance uses the same translucent background and opaque white text over both map themes', () => {
  const p = mount()
  p.message(chunk(1))
  p.writes[0].success()
  for (const theme of ['light', 'dark', undefined]) {
    p.message({ ...nav, theme, vibrate: 0 })
    assert.equal(p.render().map, p.writes[0].uri)
    const panel = p.styles.guidance
    assert.equal(panel.backgroundColor, 'rgba(20, 24, 32, 0.6)')
    assert.equal(panel.backgroundImage, undefined)
    assert.equal(panel.borderRadius, '24px')
    assert.equal(panel.opacity, undefined)
    for (const key of ['number', 'unit', 'street', 'summary']) {
      assert.equal(p.styles[key].color, '#ffffff')
    }
    p.message({ t: 'drive', theme })
    assert.equal(p.render().map, p.writes[0].uri)
    assert.equal(p.styles.guidance, undefined)
  }
  p.page.onDestroy()
})

test('compiled map overlays fit the band, keep the phone anchor and clear the rounded ends', () => {
  const p = mount()
  const s = p.styles
  const px = value => Number.parseInt(value, 10)
  const bottom = style => px(style.top) + px(style.height)
  const street = 'Đường Nguyễn Thị Minh Khai, phường Bến Thành, Thành phố Hồ Chí Minh'
  const full = { ...nav, street, speed: 125, limit: 120, over: true, est: true, vibrate: 0,
    cam: { d: 1200, limit: 100 } }
  p.message(full)
  assert.equal(p.render().street, street)
  assert.equal(s.screen.width, '212px')
  assert.equal(s.screen.height, '520px')
  assert.equal(px(s.clock.left) + px(s.clock.width) / 2, 106)
  assert.ok(bottom(s.clock) < px(s.limit.top))
  assert.equal(s.limit.left, s.speed.left)
  assert.equal(px(s.speed.top) - bottom(s.limit), 8)
  assert.equal(s.warn.top, s.limit.top)
  assert.equal(212 - px(s.warn.left) - px(s.warn.width), px(s.limit.left))
  assert.ok(bottom(s.warn) < px(s.position.top))
  assert.equal(s.position.position, 'absolute')
  assert.equal(px(s.position.left) + px(s.position.width) / 2, 106)
  assert.equal(px(s.position.top) + px(s.position.height) / 2, 328)
  assert.equal(bottom(s.guidance), 520)
  const distanceTop = px(s.guidance.top) + px(s.guidance.paddingTop)
  assert.ok(bottom(s.position) <= distanceTop)
  let y = distanceTop + px(s.distance.height)
  for (const row of [s.street, s.summary]) {
    assert.equal(row.lines, 1)
    assert.equal(row.textOverflow, 'ellipsis')
    y += px(row.marginTop) + px(row.height)
    assert.ok(y <= 414 + Math.sqrt(106 ** 2 - (px(row.width) / 2) ** 2))
  }
  p.message({ ...full, t: 'drive' })
  p.render()
  assert.equal(s.guidance, undefined)
  assert.equal(s['drive-speed'].height, '152px')
  assert.ok(bottom(s.limit) <= px(s['drive-speed'].top))
  assert.ok(bottom(s['drive-speed']) <= px(s.position.top))
  assert.ok(bottom(s.warn) <= px(s['drive-speed'].top))
  p.page.onDestroy()
})

test('summary keeps remaining distance first and omits separators for missing fields', () => {
  const p = mount()
  for (const [remain, eta, expected] of [
    ['3,2 km', '14:52', '3,2 km · 14:52'], [' 80 m ', null, '80 m'],
    [undefined, '14:52', '14:52'], [0, ' ', '0'], [null, {}, '']
  ]) {
    p.message({ t: 'nav', remain, eta })
    assert.equal(p.render().summary, expected)
  }
  p.page.onDestroy()
})

test('theme defaults to light on every update, and dark changes both pills', () => {
  const p = mount()
  for (const t of ['nav', 'drive']) {
    const msg = { t, cam: { d: 350 } }
    p.message({ ...msg, theme: 'dark' })
    assert.equal(p.render().map, undefined)
    assert.equal(p.styles.route.backgroundColor, '#1c2230')
    const darkClock = p.styles.time.color
    const darkTag = p.styles.warn.backgroundColor
    for (const theme of [undefined, 'light', 'other', null]) {
      p.message({ ...msg, theme })
      p.render()
      assert.equal(p.styles.route.backgroundColor, '#e9edf2')
      assert.notEqual(p.styles.time.color, darkClock)
      assert.equal(p.styles.clock.backgroundColor, 'transparent')
      assert.notEqual(p.styles.warn.backgroundColor, darkTag)
    }
  }
  p.page.onDestroy()
})

test('nav and drive apply each theme immediately while the next JPEG is still writing', () => {
  const p = mount()
  p.message(chunk(1))
  p.writes[0].success()
  p.message(chunk(2))
  for (const t of ['nav', 'drive']) {
    for (const theme of ['dark', 'light', 'dark', 'light']) {
      p.message({ t, theme, cam: { d: 300 } })
      assert.equal(p.page.nav.theme, theme)
      assert.equal(p.render().map, p.writes[0].uri)
      const dark = theme === 'dark'
      assert.equal(p.styles.route.backgroundColor, dark ? '#1c2230' : '#e9edf2')
      assert.equal(p.styles.time.color, dark ? '#3ddc84' : '#0b8a45')
      assert.equal(p.styles.warn.backgroundColor, dark ? 'rgba(5, 11, 20, 0.96)' : 'rgba(24, 33, 49, 0.93)')
    }
  }
  p.writes[1].success()
  assert.equal(p.render().map, p.writes[1].uri)
  assert.equal(p.styles.route.backgroundColor, '#e9edf2')
  p.page.onDestroy()
})

test('local clock follows minute boundaries and resynchronizes on show', () => {
  const p = mount()
  p.message({ t: 'drive' })
  assert.equal(p.render().time, '14:38')
  p.tick(20000)
  assert.equal(p.render().time, '14:39')
  p.page.onHide()
  assert.equal(p.timers.size, 0)
  p.tick(60000)
  p.page.onShow()
  assert.equal(p.render().time, '14:40')
  p.page.onDestroy()
  assert.equal(p.timers.size, 0)
})

function chunk(id, d = '/9j/2Q==', i = 0, n = 1) {
  return { t: 'img', id, i, n, d }
}

const mapPath = /^internal:\/\/files\/map_[a-z0-9_]+\.jpg$/

test('every frame gets a fresh URI and only the previous file is deleted after switching src', () => {
  const p = mount()
  p.message({ t: 'drive' })
  const names = new Set()
  for (const id of [1, 2, 3, 4]) {
    const previous = p.page.mapUri
    p.message(chunk(id))
    const write = p.writes.at(-1)
    assert.match(write.uri, mapPath)
    assert.ok(!names.has(write.uri))
    names.add(write.uri)
    assert.equal(p.page.mapUri, previous)
    assert.ok(!p.deletes.some(d => d.uri === previous || d.uri === write.uri))
    write.success()
    assert.equal(p.render().map, write.uri)
    assert.equal(p.deletes.length, id - 1)
    if (previous) {
      assert.equal(p.deletes.at(-1).uri, previous)
      assert.equal(p.deletes.at(-1).displayed, write.uri)
    }
  }
  p.message({ t: 'idle' })
  assert.deepEqual(p.deletes.map(d => d.uri), [...names])
  p.message({ t: 'nav' })
  p.message(chunk(1))
  p.writes.at(-1).success()
  assert.ok(!names.has(p.render().map))
  names.add(p.page.mapUri)
  p.connect.onclose()
  p.connect.onopen()
  p.message({ t: 'drive' })
  p.message(chunk(1))
  p.writes.at(-1).success()
  assert.match(p.render().map, mapPath)
  assert.ok(!names.has(p.page.mapUri))
  assert.ok(p.deletes.every(d => d.uri !== d.displayed))
  p.page.onDestroy()
})

test('a delayed startup scan removes only stale root map JPEGs and protects an in-flight write', () => {
  const p = mount()
  const root = 'internal://files/'
  assert.equal(p.lists[0].uri, root)
  p.message({ t: 'nav' })
  p.message(chunk(1))
  p.writes[0].success()
  p.message(chunk(2))
  const [first, second] = p.writes
  p.lists[0].success({ fileList: [
    { uri: root + 'map0.jpg' }, { uri: 'map1.jpg' }, { uri: 'map_old.jpg' },
    { uri: first.uri.slice(root.length) }, { uri: second.uri },
    { uri: root + 'map_notes.txt' }, { uri: 'other.jpg' }, { uri: 'map_folder.jpg', type: 'dir' },
    { uri: root + 'nested/map3.jpg' }, { uri: 'internal://cache/map4.jpg' }
  ] })
  assert.deepEqual(p.deletes.map(d => d.uri), ['map0.jpg', 'map1.jpg', 'map_old.jpg'].map(n => root + n))
  assert.equal(p.render().map, first.uri)
  second.success()
  assert.equal(p.render().map, second.uri)
  assert.equal(p.deletes.at(-1).uri, first.uri)
  assert.ok(p.deletes.every(d => d.uri !== d.displayed && d.uri !== second.uri))
  p.page.onDestroy()
})

test('failed cleanup is retried on a later switch and late scans stop after destruction', () => {
  const p = mount()
  p.message({ t: 'nav' })
  p.lists[0].success({ fileList: [] })
  for (const id of [1, 2, 3]) {
    p.message(chunk(id))
    p.writes.at(-1).success()
    if (id === 2) p.deletes[0].fail(null, 300)
  }
  p.lists[1].success({ fileList: p.writes.map(w => ({ uri: w.uri })) })
  const [first, second, third] = p.writes
  assert.deepEqual(p.deletes.map(d => d.uri), [first.uri, second.uri, first.uri])
  assert.equal(p.render().map, third.uri)
  p.page.onDestroy()

  const other = mount()
  other.page.onDestroy()
  other.lists[0].success({ fileList: [{ uri: 'map_new_session.jpg' }] })
  assert.deepEqual(other.deletes, [])
})

test('ack follows the src switch and measures reception, file write and total time separately', () => {
  const p = mount()
  p.message({ t: 'nav' })
  const sources = []
  const send = p.connect.send
  p.connect.send = options => {
    sources.push(p.render().map)
    send(options)
  }
  // Give the source assignment a cost distinct from the file write.
  let src = ''
  Object.defineProperty(p.page, 'mapUri', {
    get: () => src,
    set: uri => { p.tick(4); src = uri }
  })
  p.message(chunk(17, '2Q==', 1, 2))
  p.tick(12)
  p.message(chunk(17, '2Q==', 1, 2))
  p.tick(19)
  p.message(chunk(17, '/9j/', 0, 2))
  p.tick(23)
  assert.deepEqual(p.acks(), [])
  p.writes[0].success()
  assert.deepEqual(p.acks(), [{ t: 'ack', id: 17, ms: 58, rx: 31, wr: 23 }])
  p.message(chunk(17))
  p.message({ t: 'drive' })
  p.message(chunk(18))
  p.tick(8)
  p.writes[0].success()
  p.writes[1].success()
  p.page.onHide()
  p.page.onShow()
  assert.deepEqual(sources, p.writes.map(w => w.uri))
  assert.deepEqual(p.acks(), [
    { t: 'ack', id: 17, ms: 58, rx: 31, wr: 23 },
    { t: 'ack', id: 18, ms: 12, rx: 0, wr: 8 }
  ])
  p.page.onDestroy()
})

test('visibility delays the send without inflating src timing, replaced and expired maps are skipped', () => {
  const p = mount()
  p.message(chunk(0))
  p.writes[0].success()
  assert.deepEqual(p.acks(), [])
  p.tick(15)
  p.message({ t: 'drive' })
  assert.deepEqual(p.acks(), [{ t: 'ack', id: 0, ms: 0, rx: 0, wr: 0 }])
  p.page.onHide()
  p.message(chunk(1))
  p.writes[1].success()
  p.message(chunk(2))
  p.tick(10)
  p.writes[2].success()
  p.tick(40)
  assert.equal(p.acks().length, 1)
  p.page.onShow()
  assert.deepEqual(p.acks()[1], { t: 'ack', id: 2, ms: 10, rx: 0, wr: 10 })
  p.page.onHide()
  p.message(chunk(3))
  p.writes[3].success()
  p.tick(10000)
  p.page.onShow()
  assert.deepEqual(p.acks().map(ack => ack.id), [0, 2])
  p.page.onDestroy()
})

test('ack send errors do not retry, block later maps or interfere with expiry', () => {
  const p = mount()
  p.message({ t: 'drive' })
  const send = p.connect.send
  const attempts = []
  p.connect.send = options => {
    attempts.push(options.data.id)
    if (options.data.id === 1) throw new Error('disconnected')
    if (options.data.id === 2) return options.fail(null, 300)
    send(options)
  }
  for (const id of [1, 2, 3]) {
    p.message(chunk(id))
    p.writes[id - 1].success()
    p.message({ t: 'nav' })
    assert.equal(p.render().map, p.writes[id - 1].uri)
  }
  assert.deepEqual(attempts, [1, 2, 3])
  assert.deepEqual(p.acks(), [{ t: 'ack', id: 3, ms: 0, rx: 0, wr: 0 }])
  p.tick(10000)
  assert.equal(p.render().map, undefined)
  p.page.onDestroy()
})

test('out-of-order fragments, duplicates, missing parts and late arrivals across IDs', () => {
  const p = mount()
  p.message(nav)
  p.message(chunk(16, '/9j', 0, 2))
  p.message(chunk(17, '=', 2, 3))
  p.message(chunk(16, '/2Q==', 1, 2))
  p.message(chunk(17, '/9j', 0, 3))
  p.message(chunk(17, '/9j', 0, 3))
  p.message(chunk(17, '/2Q=', 1, 4))
  assert.equal(p.writes.length, 0)
  p.message(chunk(17, '/2Q=', 1, 3))
  assert.equal(p.writes.length, 1)
  const write = p.writes[0]
  assert.match(write.uri, mapPath)
  assert.equal(write.append, false)
  assert.deepEqual([...write.buffer], [255, 216, 255, 217])
  assert.equal(p.render().map, undefined)
  p.tick(30)
  write.success()
  assert.equal(p.render().map, write.uri)
  assert.equal(p.styles.map.width, '212px')
  assert.equal(p.styles.map.height, '520px')
  assert.equal(p.logs[0].at(-1), 30)
  p.message(chunk(17))
  p.message(chunk(15))
  assert.equal(p.writes.length, 1)
  p.page.onDestroy()
})

test('base64 decodes binary data across 6 KB slices, padded or unpadded, and rejects bad data', () => {
  const p = mount()
  p.message({ t: 'drive' })
  let id = 0
  for (const length of [1, 2, 3, 256, 23041]) {
    const bytes = Buffer.from(Array.from({ length }, (_, i) => (i * 131 + 255) % 256))
    for (const padded of [true, false]) {
      const encoded = bytes.toString('base64')
      const parts = (padded ? encoded : encoded.replace(/=+$/, '')).match(/.{1,6143}/g)
      parts.forEach((d, i) => p.message(chunk(id, d, i, parts.length)))
      const write = p.writes[id++]
      assert.equal(Object.prototype.toString.call(write.buffer), '[object Uint8Array]')
      assert.deepEqual(Buffer.from(write.buffer), bytes)
      write.success()
    }
  }
  const count = p.writes.length
  for (const d of ['', 'A', '***=', 'ab==cd==', 'AAAA=', 'A===', '2Q=', '2Qé=', null]) {
    p.message(chunk(id++, d))
  }
  for (const bad of [{ i: -1 }, { n: 0 }, { i: 1 }, { id: '17' }, { n: 1.5 }]) {
    p.message({ ...chunk(id++), ...bad })
  }
  assert.equal(p.writes.length, count)
  assert.equal(p.acks().length, count)
  p.page.onDestroy()
})

test('writes skip busy IDs, preserve the last good map on failure and never block overlays or vibration', () => {
  const p = mount()
  p.message(nav)
  p.message(chunk(1))
  p.message({ ...chunk(2, '/9j/', 0, 2), vibrate: 1 })
  p.message({ t: 'drive', speed: 37, theme: 'dark' })
  assert.equal(p.render()['drive-value'], '37')
  p.tick()
  assert.deepEqual(p.pulses, ['short', 'short'])
  p.writes[0].success()
  p.message(chunk(2, '2Q==', 1, 2))
  p.message(chunk(2, '/9j/', 0, 2))
  assert.equal(p.writes.length, 1)
  p.message(chunk(3))
  assert.equal(p.render().map, p.writes[0].uri)
  p.writes[1].fail(null, 300)
  assert.equal(p.render().map, p.writes[0].uri)
  assert.deepEqual(p.deletes.map(d => d.uri), [p.writes[1].uri])
  p.message(chunk(4))
  assert.notEqual(p.writes[2].uri, p.writes[1].uri)
  p.writes[2].success()
  assert.equal(p.render().map, p.writes[2].uri)
  p.message(chunk(5))
  p.writes[3].success()
  assert.equal(p.render().map, p.writes[3].uri)
  assert.deepEqual(p.acks().map(ack => ack.id), [1, 4, 5])
  assert.deepEqual(p.screen, [true])
  p.page.onDestroy()
})

test('only complete, fresh maps reset the ten-second deadline and overlays survive expiry', () => {
  const p = mount()
  p.message(nav)
  p.message(chunk(1))
  p.writes[0].success()
  p.tick(7000)
  p.message(chunk(2))
  p.tick(200)
  p.writes[1].success()
  p.tick(9799)
  p.message({ ...nav, theme: 'dark', vibrate: 0 })
  p.message(chunk(3, '/9j/', 0, 2))
  assert.equal(p.render().map, p.writes[1].uri)
  p.tick(1)
  assert.equal(p.render().map, undefined)
  assert.equal(p.deletes.at(-1).uri, p.writes[1].uri)
  assert.equal(p.deletes.at(-1).displayed, '')
  assert.equal(p.styles.route.backgroundColor, '#1c2230')
  assert.equal(p.render().summary, '3,2 km · 14:52')
  p.message(chunk(4))
  p.tick(10001)
  p.writes[2].success()
  assert.equal(p.render().map, undefined)
  assert.equal(p.deletes.at(-1).uri, p.writes[2].uri)
  p.message(chunk(5))
  p.writes[3].success()
  assert.equal(p.render().map, p.writes[3].uri)
  assert.deepEqual(p.acks().map(ack => ack.id), [1, 2, 5])
  p.page.mapError()
  assert.equal(p.render().map, undefined)
  p.page.onDestroy()
})

test('idle, disconnect and destruction discard pending images and allow a new ID sequence', () => {
  const p = mount()
  p.message(nav)
  p.message(chunk(72))
  p.message({ t: 'idle' })
  p.message({ t: 'drive' })
  p.message(chunk(0))
  assert.equal(p.writes.length, 1)
  p.writes[0].success()
  assert.equal(p.render().map, undefined)
  p.message(chunk(1))
  p.writes[1].success()
  assert.equal(p.render().map, p.writes[1].uri)
  p.message(chunk(2, 'AAA', 0, 2))
  p.connect.onclose()
  assert.equal(p.timers.size, 0)
  p.connect.onopen()
  p.message(nav)
  p.message(chunk(2, 'A', 1, 2))
  assert.equal(p.writes.length, 2)
  assert.equal(p.render().map, undefined)
  p.message(chunk(3))
  p.page.onDestroy()
  p.writes[2].success()
  assert.equal(p.timers.size, 0)
  assert.equal(p.page.mapUri, '')
  assert.deepEqual(p.deletes.map(d => d.uri), p.writes.map(w => w.uri))
  assert.deepEqual(p.acks().map(ack => ack.id), [1])
})
