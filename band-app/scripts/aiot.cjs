const fs = require('node:fs')
const path = require('node:path')
const { execFileSync } = require('node:child_process')
const { X509Certificate } = require('node:crypto')
const manifest = require('../src/manifest.json')

const mode = process.argv[2]
if (!['build', 'release'].includes(mode)) throw new Error('Expected build or release')
const root = path.resolve(__dirname, '..')
const tmp = path.join(root, '.tmp')
fs.mkdirSync(tmp, { recursive: true })

// Toolkit 2.0.5 creates a sibling .temp_<project> and a user-profile .vela.
// Give it a fresh working directory so both stay inside this project.
const scratch = fs.mkdtempSync(path.join(tmp, 'aiot-'))
const cwd = path.join(scratch, 'project')
try {
  fs.mkdirSync(cwd)
  for (const item of ['src', 'sign', 'package.json']) {
    fs.cpSync(path.join(root, item), path.join(cwd, item), { recursive: true })
  }
  execFileSync(process.execPath, [require.resolve('aiot-toolkit/lib/bin.js'), mode], {
    cwd,
    stdio: 'inherit',
    env: { ...process.env, HOME: scratch, USERPROFILE: scratch, TEMP: scratch, TMP: scratch, TMPDIR: scratch }
  })

  // Some CLI errors return exit code zero. Accept only a fresh, locally signed RPK.
  const output = path.join(cwd, 'dist')
  const suffix = mode === 'release' ? 'release' : 'debug'
  const name = fs.existsSync(output) && fs.readdirSync(output).find(file =>
    file.startsWith(manifest.package + '.' + suffix + '.') && file.endsWith('.rpk'))
  if (!name) throw new Error('AIoT did not produce an RPK')
  const rpk = fs.readFileSync(path.join(output, name))
  const certDir = fs.existsSync(path.join(cwd, 'sign', suffix, 'certificate.pem')) ? suffix : ''
  const cert = new X509Certificate(fs.readFileSync(path.join(cwd, 'sign', certDir, 'certificate.pem')))
  if (!rpk.includes(cert.raw)) throw new Error('Expected signing certificate missing from RPK')

  fs.mkdirSync(path.join(root, 'dist'), { recursive: true })
  fs.writeFileSync(path.join(root, 'dist', name), rpk)
  console.log('dist/' + name + ' (' + rpk.length + ' bytes)')
} finally {
  fs.rmSync(scratch, { recursive: true, force: true, maxRetries: 3 })
}
