const lifetime = 10000
const directory = 'internal://files/'
const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/'
const codes = new Uint8Array(128)
for (let i = 0; i < alphabet.length; i++) codes[alphabet.charCodeAt(i)] = i + 1

// Read across arbitrary chunk boundaries. Avoid joining all the strings or
// allocating a second, binary string (the return type of crypto.atob).
function decode(parts, length) {
  const bytes = new Uint8Array(Math.floor(length * 3 / 4))
  let bits = 0
  let value = 0
  let size = 0
  let padding = 0
  for (let i = 0; i < parts.length; i++) {
    const part = parts[i]
    for (let j = 0; j < part.length; j++) {
      const c = part.charCodeAt(j)
      if (c === 61) {
        if (++padding > 2) return null
        continue
      }
      if (padding || !codes[c]) return null
      value = (value << 6) | (codes[c] - 1)
      bits += 6
      if (bits >= 8) {
        bits -= 8
        bytes[size++] = value >>> bits
      }
    }
  }
  if (!size || bits === 6 || (padding && length % 4) || (value & ((1 << bits) - 1))) return null
  return bytes.subarray(0, size)
}

function index(value) {
  return typeof value === 'number' && value >= 0 && value % 1 === 0
}

export function createMap(file, display) {
  // Phone IDs can restart after idle or reconnect. Never reuse a decoder URI.
  const prefix = directory + 'map_' + Date.now().toString(36) + '_' +
    Math.floor(Math.random() * 0x1000000).toString(36) + '_'
  let sequence = 0
  let latest = -1
  let frame = null
  let writing = null
  let current = ''
  let disposed = false
  let retrySweep = false
  let generation = 0
  let expiry = null
  let deadline = 0

  function cleanupFailed() {
    retrySweep = true
  }

  function remove(uri) {
    if (!uri || uri === current || uri === writing) return
    try {
      file.delete({ uri, fail: cleanupFailed })
    } catch (e) {
      cleanupFailed()
    }
  }

  // Scan once on startup and again only if cleanup fails. A late listing
  // can include both the displayed file and the next write.
  function sweep(previous) {
    retrySweep = false
    try {
      file.list({
        uri: directory,
        success: ({ fileList }) => {
          if (disposed) return
          for (let i = 0; i < fileList.length; i++) {
            const entry = fileList[i]
            const uri = entry.uri
            if (typeof uri !== 'string' || entry.type === 'dir') continue
            const name = uri.indexOf(directory) === 0 ? uri.slice(directory.length) : uri
            if (/^map[^/]*\.jpg$/.test(name) && directory + name !== previous) remove(directory + name)
          }
        },
        fail: cleanupFailed
      })
    } catch (e) {
      cleanupFailed()
    }
  }

  sweep()

  function show(uri, timing) {
    const previous = current
    current = uri
    display(uri, timing)
    if (retrySweep && !disposed) sweep(previous)
    remove(previous)
  }

  function clear() {
    if (expiry !== null) clearTimeout(expiry)
    expiry = null
    deadline = 0
    show('')
  }

  function write(id, buffer, start, received) {
    const session = generation
    const uri = prefix + sequence++ + '.jpg'
    const timing = { id, start, rx: received - start }
    const started = Date.now()
    writing = uri
    function fail(data, code) {
      if (writing !== uri) return
      writing = null
      remove(uri)
      console.warn('Map write failed', id, code, Date.now() - started, 'ms')
    }
    try {
      file.writeArrayBuffer({
        uri, buffer, append: false, fail,
        success: () => {
          if (writing !== uri) return
          writing = null
          const now = Date.now()
          timing.wr = now - started
          console.log('Map', id, buffer.length, 'bytes, receive/decode/write ms',
            timing.rx, started - received, timing.wr)
          if (session !== generation || now - received >= lifetime) {
            remove(uri)
            return
          }
          if (expiry !== null) clearTimeout(expiry)
          deadline = received + lifetime
          expiry = setTimeout(clear, deadline - now)
          show(uri, timing)
        }
      })
    } catch (e) {
      fail(null, e.message)
    }
  }

  function push(msg, arrived) {
    const { id, i, n, d } = msg
    if (!index(id) || id < latest || !index(i) || !index(n) || i >= n ||
        typeof d !== 'string' || !d.length) return
    if (id > latest) {
      latest = id
      // Skip the entire ID if any of its chunks arrived during a write.
      frame = writing ? null : { parts: [], count: 0, length: 0, n, start: arrived }
    }
    if (!frame || frame.n !== n || frame.parts[i] !== undefined) return
    frame.length += d.length
    // Bound memory even if the sender misreports the frame size or count.
    if (frame.length > 512 * 1024 || n > 1024) {
      frame = null
      return
    }
    frame.parts[i] = d
    if (++frame.count !== n) return
    const start = frame.start
    const buffer = decode(frame.parts, frame.length)
    frame = null
    if (buffer) write(id, buffer, start, arrived)
    else console.warn('Invalid map base64', id)
  }

  return {
    push,
    resume() {
      if (deadline && Date.now() >= deadline) clear()
    },
    reset(destroyed) {
      disposed = destroyed
      // An outstanding write is discarded when its callback arrives.
      generation++
      latest = -1
      frame = null
      clear()
    }
  }
}
