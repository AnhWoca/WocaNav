const { Resvg } = require('@resvg/resvg-js')
const { writeFileSync } = require('node:fs')

// All turn glyphs share a 144 px square, with no font or SVG support needed at runtime.
function save(name, body, size = 144) {
  const svg = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 144 144" width="' +
    size + '" height="' + size + '" fill="white">' + body + '</svg>'
  writeFileSync('src/common/' + name + '.png', new Resvg(svg).render().asPng())
}

function road(path, width = 23) {
  return '<path d="' + path + '" fill="none" stroke="white" stroke-width="' +
    width + '" stroke-linecap="round" stroke-linejoin="round"/>'
}

function mirror(shape) {
  return '<g transform="translate(144 0) scale(-1 1)">' + shape + '</g>'
}

const turn = road('M116 123V83Q116 48 81 48H23 M54 15L20 48L54 81')
const slight = road('M102 124V96Q102 86 94 78L36 20 M32 70V19H83')
save('left', turn)
save('right', mirror(turn))
save('slight-left', slight)
save('slight-right', mirror(slight))
save('straight', road('M72 123V21 M30 62L72 20L114 62'))
save('u-turn', road('M121 124V57A40 40 0 0 0 41 57V105 M12 79L41 108L70 79', 19))
save('roundabout', road('M72 133V116A33 33 0 1 1 99 102 M72 50V12 M49 33L72 11L95 33', 16))
save('arrive', '<path fill-rule="evenodd" d="M72 135C61 122 23 83 23 56a49 49 0 1 1 98 0c0 27-38 66-49 79ZM72 35a21 21 0 1 0 0 42a21 21 0 1 0 0-42Z"/>')
// The app icon is design/band-icon-round.png (copied by hand), not drawn here.
// save('icon', '<circle cx="72" cy="72" r="72" fill="#086AF5"/>' +
//   '<path d="M63 24Q66 17 71 24L118 103Q121 111 113 109L74 96L39 118Q32 122 33 113Z" transform="rotate(18 72 72)"/>', 192)


// Road hazard tag icons, same 18 px size and stroke weight as the camera.

save('cam-cctv', '<g transform="scale(6)"><path d="M3 7.6L17.6 3.6Q18.6 3.3 18.9 4.3L20.1 8.6Q20.4 9.6 19.4 9.9L4.8 13.9Q3.8 14.2 3.5 13.2L2.3 8.9Q2 7.9 3 7.6ZM.9 11.4L2.7 10.9 3.9 15.2 2.1 15.7Q1.5 15.8 1.3 15.2ZM11.6 12.9L15.2 11.9 15.6 13.4 12 14.4ZM12.8 13.6H14.6V15.6H19.2V17.4H13.8Q12.8 17.4 12.8 16.4ZM19.2 12.5H21.2V20.5H19.2Z" fill="#ffffff"/></g>', 30)
save('hzw-light', '<g transform="scale(6)" fill="none" stroke="#ffffff" stroke-width="2.1" stroke-linecap="round" stroke-linejoin="round"><path d="M8.5 2h7q1.5 0 1.5 1.5v14q0 1.5-1.5 1.5h-7Q7 19 7 17.5v-14Q7 2 8.5 2M12 19v3"/><circle cx="12" cy="6" r="2.1" fill="#ff5a5a" stroke="none"/><circle cx="12" cy="10.5" r="2.1" fill="#ffce66" stroke="none"/><circle cx="12" cy="15" r="2.1" fill="#4ade80" stroke="none"/></g>', 30)
save('hzw-rail', '<g transform="scale(6)" fill="none" stroke="#ffffff" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="M5 2.5l14 11M19 2.5l-14 11M12 8v14M8.5 22h7"/></g>', 30)
save('hzw-bump', '<g transform="scale(6)" fill="none" stroke="#ffffff" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M2 17h3.5c2.5 0 3.2-9 6.5-9s4 9 6.5 9H22M2 21h20M9.6 11.5l-1 3.5M14.4 11.5l1 3.5"/></g>', 30)

// Composite these on the band, independently of the phone's compressed map.
const halo = '<defs><radialGradient id="halo"><stop offset=".73" stop-color="#225eb5" stop-opacity=".43"/>' +
  '<stop offset=".94" stop-color="#2f80ed" stop-opacity=".2"/>' +
  '<stop offset="1" stop-color="#2f80ed" stop-opacity="0"/></radialGradient></defs>' +
  '<circle cx="72" cy="72" r="72" fill="url(#halo)"/>'
const disc = halo + '<circle cx="72" cy="72" r="54"/>'
save('position-up', disc +
  '<path d="M72 39L45 101L72 88L99 101Z" fill="#2f80ed" ' +
  'stroke="#2f80ed" stroke-width="5" stroke-linejoin="round"/>', 64)

save('position-dot', '<defs><radialGradient id="glow">' +
  '<stop offset=".48" stop-color="#1465dc" stop-opacity=".48"/>' +
  '<stop offset="1" stop-color="#2f80ed" stop-opacity="0"/></radialGradient></defs>' +
  '<circle cx="72" cy="72" r="72" fill="url(#glow)"/>' +
  '<circle cx="72" cy="72" r="36"/><circle cx="72" cy="72" r="27" fill="#2f80ed"/>', 64)

save('position-bike', disc + '<circle cx="72" cy="72" r="48" fill="#126ae5"/>' +
  '<g fill="none" stroke="white" stroke-width="7">' +
  '<circle cx="48" cy="84" r="11"/><circle cx="96" cy="84" r="11"/></g>' +
  road('M74 45H84L96 84 M89 57H97 M48 84H75L88 62', 6) +
  '<path d="M35 56H52L59 61H65Q72 51 85 58L77 81H65Q60 67 45 66L35 61Z"/>', 64)

save('position-car', disc + '<circle cx="72" cy="72" r="48" fill="#126ae5"/>' +
  '<path d="M44 80V70L52 52Q54 48 59 48H85Q90 48 92 52L100 70V80Z" fill="white"/>' +
  '<path d="M56 54H88L94 68H50Z" fill="#126ae5"/>' +
  '<rect x="44" y="78" width="12" height="12" rx="4" fill="white"/>' +
  '<rect x="88" y="78" width="12" height="12" rx="4" fill="white"/>' +
  '<circle cx="54" cy="74" r="4" fill="#126ae5"/><circle cx="90" cy="74" r="4" fill="#126ae5"/>', 64)

// Vela supports solid borders only. Bake the dashes into the white sign face.
save('estimated', '<circle cx="72" cy="72" r="72"/>' +
  '<circle cx="72" cy="72" r="65" fill="none" stroke="#737d8b" stroke-width="13" ' +
  'stroke-dasharray="24 10.034"/>', 80)
