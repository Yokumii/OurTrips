import { execFileSync } from 'node:child_process'
import { mkdir, mkdtemp, readFile, rm, writeFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'

// Generates public/map/cities.json from Aliyun DataV GeoAtlas:
// China prefecture-level city boundaries (WGS-84 shifted, simplified together with mapshaper)
// plus outside world tiles with cx/cy centres for Fog of War and footprint maps.

const root = fileURLToPath(new URL('../', import.meta.url))
const output = join(root, 'public/map/cities.json')
const source = 'https://geo.datav.aliyun.com/areas_v3/bound'
const WHOLE = new Set(['11', '12', '31', '50', '71', '81', '82'])
const TAIWAN = '71'
const MAPSHAPER = 'mapshaper@0.6.102'
const SIMPLIFY = '22%'
const WORLD_LATITUDE = 85
const TILE = 10
const NEAR = { east: 150, north: 60, south: 0, west: 60 }

function toGcj02(longitude, latitude) {
  const a = 6378245
  const ee = 0.006693421622965943
  const x = longitude - 105
  const y = latitude - 35
  let dLat =
    -100 +
    2 * x +
    3 * y +
    0.2 * y * y +
    0.1 * x * y +
    0.2 * Math.sqrt(Math.abs(x)) +
    ((20 * Math.sin(6 * x * Math.PI) + 20 * Math.sin(2 * x * Math.PI)) * 2) / 3 +
    ((20 * Math.sin(y * Math.PI) + 40 * Math.sin((y / 3) * Math.PI)) * 2) / 3 +
    ((160 * Math.sin((y / 12) * Math.PI) + 320 * Math.sin((y * Math.PI) / 30)) * 2) / 3
  let dLng =
    300 +
    x +
    2 * y +
    0.1 * x * x +
    0.1 * x * y +
    0.1 * Math.sqrt(Math.abs(x)) +
    ((20 * Math.sin(6 * x * Math.PI) + 20 * Math.sin(2 * x * Math.PI)) * 2) / 3 +
    ((20 * Math.sin(x * Math.PI) + 40 * Math.sin((x / 3) * Math.PI)) * 2) / 3 +
    ((150 * Math.sin((x / 12) * Math.PI) + 300 * Math.sin((x / 30) * Math.PI)) * 2) / 3
  const radians = (latitude / 180) * Math.PI
  const magic = 1 - ee * Math.sin(radians) ** 2
  dLat = (dLat * 180) / (((a * (1 - ee)) / (magic * Math.sqrt(magic))) * Math.PI)
  dLng = (dLng * 180) / ((a / Math.sqrt(magic)) * Math.cos(radians) * Math.PI)
  return [longitude + dLng, latitude + dLat]
}

function toWgs84(longitude, latitude) {
  let guess = [longitude, latitude]
  for (let step = 0; step < 10; step += 1) {
    const [slng, slat] = toGcj02(guess[0], guess[1])
    const dlng = slng - longitude
    const dlat = slat - latitude
    guess = [guess[0] - dlng, guess[1] - dlat]
    if (Math.abs(dlng) < 1e-9 && Math.abs(dlat) < 1e-9) break
  }
  return guess
}

function toWgsGeometry(geometry) {
  const ring = (points) => points.map(([lng, lat]) => toWgs84(lng, lat))
  const polygon = (rings) => rings.map(ring)
  return geometry.type === 'Polygon'
    ? { ...geometry, coordinates: polygon(geometry.coordinates) }
    : { ...geometry, coordinates: geometry.coordinates.map(polygon) }
}

function getWorldTiles() {
  const features = []
  const square = (west, south, size) => {
    const east = west + size
    const north = Math.min(south + size, WORLD_LATITUDE)
    features.push({
      geometry: {
        coordinates: [[[west, south], [east, south], [east, north], [west, north], [west, south]]],
        type: 'Polygon',
      },
      properties: {},
      type: 'Feature',
    })
  }
  for (let west = -180; west < 180; west += TILE) {
    for (let south = -WORLD_LATITUDE; south < WORLD_LATITUDE; south += TILE) {
      const near =
        west < NEAR.east &&
        west + TILE > NEAR.west &&
        south < NEAR.north &&
        south + TILE > NEAR.south
      if (!near) {
        square(west, south, TILE)
        continue
      }
      const size = TILE / 4
      for (let x = west; x < west + TILE; x += size) {
        for (let y = south; y < Math.min(south + TILE, WORLD_LATITUDE); y += size) {
          square(x, y, size)
        }
      }
    }
  }
  return { features, type: 'FeatureCollection' }
}

function getCentre(geometry) {
  const polygons = geometry.type === 'Polygon' ? [geometry.coordinates] : geometry.coordinates
  const points = polygons.flatMap(([outer]) => outer)
  const lngs = points.map(([lng]) => lng)
  const lats = points.map(([, lat]) => lat)
  const round = (v) => Math.round(v * 1000) / 1000
  return {
    cx: round((Math.min(...lngs) + Math.max(...lngs)) / 2),
    cy: round((Math.min(...lats) + Math.max(...lats)) / 2),
  }
}

async function fetchJson(name) {
  const res = await fetch(`${source}/${name}.json`)
  if (!res.ok) throw new Error(`${name}: ${res.status} ${res.statusText}`)
  return res.json()
}

const [cities, provinces] = await Promise.all([
  fetchJson('100000_full_city'),
  fetchJson('100000_full'),
])

const regions = [
  ...cities.features.filter(({ properties }) => {
    const id = String(properties.adcode)
    return !id.endsWith('_JD') && !WHOLE.has(id.slice(0, 2))
  }),
  ...provinces.features.filter(({ properties }) =>
    WHOLE.has(String(properties.adcode).slice(0, 2)),
  ),
].map(({ geometry, properties }) => {
  const id = String(properties.adcode)
  return {
    geometry: id.startsWith(TAIWAN) ? geometry : toWgsGeometry(geometry),
    properties: { id, name: properties.name },
    type: 'Feature',
  }
})

const work = await mkdtemp(join(tmpdir(), 'city-boundaries-'))
try {
  const input = join(work, 'regions.json')
  const simplified = join(work, 'cities.json')
  const tiles = join(work, 'tiles.json')
  const outline = join(work, 'outside.json')
  const mapshaper = (...args) =>
    execFileSync('npx', ['-y', MAPSHAPER, ...args], { stdio: 'inherit' })
  const precision = 'precision=0.0001'

  await writeFile(input, JSON.stringify({ features: regions, type: 'FeatureCollection' }))
  mapshaper(input, '-simplify', SIMPLIFY, 'keep-shapes', '-clean', '-o', 'format=geojson', precision, simplified)

  await writeFile(tiles, JSON.stringify(getWorldTiles()))
  mapshaper(simplified, 'name=china', '-dissolve', '-i', tiles, 'name=world', '-erase', 'china', 'target=world', '-o', 'format=geojson', precision, outline)

  const { features } = JSON.parse(await readFile(simplified, 'utf8'))
  const erased = JSON.parse(await readFile(outline, 'utf8'))
  const outside = (erased.geometries ?? erased.features.map((f) => f.geometry)).map((geometry) => ({
    geometry,
    properties: { fogged: true, id: 'outside', name: '' },
    type: 'Feature',
  }))
  const centred = [...features, ...outside].map((feature) => ({
    ...feature,
    properties: { ...feature.properties, ...getCentre(feature.geometry) },
  }))

  await mkdir(join(root, 'public/map'), { recursive: true })
  await writeFile(output, `${JSON.stringify({ features: centred, type: 'FeatureCollection' })}\n`)
  console.log(`Wrote ${features.length} cities + ${outside.length} outside tiles to ${output}`)
} finally {
  await rm(work, { force: true, recursive: true })
}
