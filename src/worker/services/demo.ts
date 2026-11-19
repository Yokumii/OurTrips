import type { DrizzleD1Database } from 'drizzle-orm/d1'
import type * as schema from '../db/schema.ts'
import { bills, media, moments, places, trips } from '../db/schema.ts'
import { generateId } from './crypto.ts'

/** Render a tasteful, crisp editorial SVG postcard stored directly in R2 (works 100% offline). */
function makePostcardSvg(opts: {
  title: string
  subtitle: string
  palette: [string, string, string]
  shape: 'mountain' | 'lake' | 'city' | 'sunset' | 'coffee' | 'oldtown'
}): string {
  const [c1, c2, c3] = opts.palette
  const art =
    opts.shape === 'mountain'
      ? `<path d="M0 440 L180 230 L340 340 L520 180 L760 440 Z" fill="${c3}" opacity="0.55"/>
         <path d="M120 460 L340 250 L580 390 L800 240 L800 600 L0 600 Z" fill="${c3}" opacity="0.88"/>
         <circle cx="630" cy="140" r="46" fill="#fff7ed" opacity="0.85"/>`
      : opts.shape === 'lake'
        ? `<circle cx="400" cy="210" r="64" fill="#fef3c7" opacity="0.85"/>
           <path d="M0 320 Q200 280 400 310 T800 295 L800 600 L0 600 Z" fill="${c3}" opacity="0.72"/>
           <line x1="250" y1="360" x2="550" y2="360" stroke="#ffffff" stroke-width="4" opacity="0.45" stroke-linecap="round"/>
           <line x1="310" y1="395" x2="490" y2="395" stroke="#ffffff" stroke-width="3" opacity="0.35" stroke-linecap="round"/>`
        : opts.shape === 'coffee'
          ? `<rect x="260" y="190" width="240" height="190" rx="28" fill="#ffffff" opacity="0.9"/>
             <path d="M500 225 C560 225 560 325 500 325" fill="none" stroke="#ffffff" stroke-width="24" opacity="0.9"/>
             <ellipse cx="380" cy="215" rx="95" ry="22" fill="${c3}"/>
             <rect x="210" y="395" width="340" height="18" rx="9" fill="#ffffff" opacity="0.7"/>`
          : opts.shape === 'oldtown'
            ? `<path d="M80 360 Q400 220 720 360 L660 390 Q400 280 140 390 Z" fill="${c3}" opacity="0.9"/>
               <rect x="190" y="365" width="420" height="175" fill="#fffbeb" opacity="0.85"/>
               <circle cx="400" cy="445" r="48" fill="${c3}" opacity="0.75"/>`
            : opts.shape === 'sunset'
              ? `<circle cx="400" cy="280" r="95" fill="#fed7aa" opacity="0.9"/>
                 <path d="M0 350 L800 350 L800 600 L0 600 Z" fill="${c3}" opacity="0.8"/>
                 <path d="M120 350 L260 250 L410 350 Z" fill="${c3}" opacity="0.6"/>`
              : `<rect x="110" y="240" width="90" height="360" rx="6" fill="${c3}" opacity="0.7"/>
                 <rect x="230" y="160" width="110" height="440" rx="6" fill="${c3}" opacity="0.85"/>
                 <rect x="380" y="210" width="120" height="390" rx="6" fill="${c3}" opacity="0.78"/>
                 <rect x="540" y="130" width="130" height="470" rx="6" fill="${c3}" opacity="0.9"/>`

  return `<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 800 600" width="800" height="600">
  <defs>
    <linearGradient id="bg" x1="0" y1="0" x2="1" y2="1">
      <stop offset="0%" stop-color="${c1}"/>
      <stop offset="100%" stop-color="${c2}"/>
    </linearGradient>
  </defs>
  <rect width="800" height="600" fill="url(#bg)"/>
  ${art}
  <rect x="36" y="486" width="728" height="78" rx="16" fill="rgba(17,17,16,0.46)"/>
  <text x="64" y="524" fill="#ffffff" font-family="-apple-system,BlinkMacSystemFont,sans-serif" font-size="26" font-weight="600">${opts.title}</text>
  <text x="64" y="550" fill="rgba(255,255,255,0.82)" font-family="ui-monospace,monospace" font-size="16">${opts.subtitle}</text>
</svg>`
}

export async function seedDemoTrips(
  db: DrizzleD1Database<typeof schema>,
  bucket: R2Bucket,
  spaceId: string,
  authorId: string,
): Promise<{ trips: number; places: number; moments: number }> {
  const now = new Date().toISOString()

  const placeDefs = [
    {
      key: 'nanjing',
      name: '南京先锋书店（五台山店）',
      latitude: 32.0497,
      longitude: 118.7745,
      kind: 'spot',
      province: '江苏省',
      city: '南京市',
      district: '鼓楼区',
      note: '防空洞改造的宝藏书店，适合雨天待一下午',
    },
    {
      key: 'suzhou',
      name: '苏州平江路茶馆',
      latitude: 31.3168,
      longitude: 120.6345,
      kind: 'cafe',
      province: '江苏省',
      city: '苏州市',
      district: '姑苏区',
      note: '临河听雨喝碧螺春',
    },
    {
      key: 'hangzhou',
      name: '杭州西湖曲院风荷',
      latitude: 30.2517,
      longitude: 120.1322,
      kind: 'park',
      province: '浙江省',
      city: '杭州市',
      district: '西湖区',
      note: '清晨人最少，雾气很好看',
    },
    {
      key: 'kunming',
      name: '昆明翠湖老街米线',
      latitude: 25.0484,
      longitude: 102.7037,
      kind: 'restaurant',
      province: '云南省',
      city: '昆明市',
      district: '五华区',
      note: '小锅米线加双份臭豆腐绝配',
    },
    {
      key: 'dali',
      name: '大理洱海生态廊道',
      latitude: 25.7145,
      longitude: 100.1812,
      kind: 'park',
      province: '云南省',
      city: '大理白族自治州',
      district: '大理市',
      note: '骑行看苍山雪和洱海日落',
    },
    {
      key: 'lijiang',
      name: '丽江白沙古镇咖啡屋',
      latitude: 26.9592,
      longitude: 100.2149,
      kind: 'cafe',
      province: '云南省',
      city: '丽江市',
      district: '玉龙县',
      note: '二楼露台正对玉龙雪山',
    },
  ]

  const placeIdMap = new Map<string, string>()
  for (const p of placeDefs) {
    const id = generateId('plc')
    placeIdMap.set(p.key, id)
    await db.insert(places).values({
      id,
      spaceId,
      name: p.name,
      latitude: p.latitude,
      longitude: p.longitude,
      kind: p.kind,
      province: p.province,
      city: p.city,
      district: p.district,
      note: p.note,
      createdBy: authorId,
      createdAt: now,
      updatedAt: now,
    })
  }

  const trip1Id = generateId('trp')
  const trip2Id = generateId('trp')

  await db.insert(trips).values([
    {
      id: trip1Id,
      spaceId,
      slug: `jiangnan-spring-${trip1Id.slice(-4)}`,
      title: '江南周末自驾慢游',
      startDate: '2025-04-11',
      endDate: '2025-04-13',
      description: '从南京出发一路向南，穿过苏州平江路到杭州西湖，三天两夜慢慢晃悠。',
      color: '#3b82f6',
      straightLegsJson: '[]',
      waypointsJson: '[]',
      createdBy: authorId,
      createdAt: now,
      updatedAt: now,
    },
    {
      id: trip2Id,
      spaceId,
      slug: `yunnan-autumn-${trip2Id.slice(-4)}`,
      title: '彩云之南环线：昆明 · 大理 · 丽江',
      startDate: '2026-05-01',
      endDate: '2026-05-05',
      description: '从杭州直飞昆明，再沿滇西一路向北看苍山洱海和玉龙雪山。',
      color: '#10b981',
      straightLegsJson: JSON.stringify([
        { from: placeIdMap.get('hangzhou'), to: placeIdMap.get('kunming'), mode: 'plane' },
      ]),
      waypointsJson: '[]',
      createdBy: authorId,
      createdAt: now,
      updatedAt: now,
    },
  ])

  const momentDefs = [
    {
      tripId: trip1Id,
      placeKey: 'nanjing',
      occurredAt: '2025-04-11T15:30:00+08:00',
      text: '周五请了半天假从南京出发，先来五台山先锋书店盖章买明信片，斜坡走廊的光影依然耐看。',
      cost: {
        kind: 'general' as const,
        items: ['明信片', '手冲咖啡'],
        verdict: 'good' as const,
        amount: 68,
        currency: 'CNY',
        people: 2,
      },
      photo: {
        title: '南京 · 先锋书店',
        subtitle: '2025.04.11 · 32.05°N 118.77°E',
        palette: ['#334155', '#64748b', '#1e293b'] as [string, string, string],
        shape: 'city' as const,
      },
    },
    {
      tripId: trip1Id,
      placeKey: 'suzhou',
      occurredAt: '2025-04-12T11:20:00+08:00',
      text: '开到苏州正好飘小雨，躲进平江路河边小馆喝明前碧螺春，顺便吃了碗三虾面。',
      cost: {
        kind: 'food' as const,
        items: ['三虾面', '碧螺春', '桂花糕'],
        verdict: 'good' as const,
        amount: 146,
        currency: 'CNY',
        people: 2,
      },
      photo: {
        title: '苏州 · 平江路茶馆',
        subtitle: '2025.04.12 · 31.32°N 120.63°E',
        palette: ['#78716c', '#a8a29e', '#44403c'] as [string, string, string],
        shape: 'oldtown' as const,
      },
    },
    {
      tripId: trip1Id,
      placeKey: 'hangzhou',
      occurredAt: '2025-04-13T08:15:00+08:00',
      text: '周日早起绕西湖走了一段，曲院风荷晨雾刚散，水面像镜子一样平静。',
      cost: null,
      photo: {
        title: '杭州 · 西湖晨雾',
        subtitle: '2025.04.13 · 30.25°N 120.13°E',
        palette: ['#0f766e', '#2dd4bf', '#134e4a'] as [string, string, string],
        shape: 'lake' as const,
      },
    },
    {
      tripId: trip2Id,
      placeKey: 'kunming',
      occurredAt: '2026-05-01T18:40:00+08:00',
      text: '落地昆明直奔翠湖附近吃第一顿小锅米线，酸腌菜和肉末香迷糊了，气候太舒服。',
      cost: {
        kind: 'food' as const,
        items: ['小锅米线', '烤饵块', '木瓜水'],
        verdict: 'good' as const,
        amount: 54,
        currency: 'CNY',
        people: 2,
      },
      photo: {
        title: '昆明 · 翠湖傍晚',
        subtitle: '2026.05.01 · 25.05°N 102.70°E',
        palette: ['#b45309', '#f59e0b', '#78350f'] as [string, string, string],
        shape: 'sunset' as const,
      },
    },
    {
      tripId: trip2Id,
      placeKey: 'dali',
      occurredAt: '2026-05-03T17:10:00+08:00',
      text: '租车沿着洱海生态廊道骑了二十多公里，傍晚风吹过来全是青草味，丁达尔光洒在苍山上。',
      cost: {
        kind: 'general' as const,
        items: ['单车租借', '海边汽水'],
        verdict: 'good' as const,
        amount: 80,
        currency: 'CNY',
        people: 2,
      },
      photo: {
        title: '大理 · 洱海生态廊道',
        subtitle: '2026.05.03 · 25.71°N 100.18°E',
        palette: ['#1d4ed8', '#38bdf8', '#1e3a8a'] as [string, string, string],
        shape: 'lake' as const,
      },
    },
    {
      tripId: trip2Id,
      placeKey: 'lijiang',
      occurredAt: '2026-05-05T10:30:00+08:00',
      text: '最后一站留给白沙古镇，在木楼二层喝一杯云南小粒豆手冲，抬头就是日照金山后的雪顶。',
      cost: {
        kind: 'food' as const,
        items: ['云南手冲', '鲜花饼'],
        verdict: 'good' as const,
        amount: 92,
        currency: 'CNY',
        people: 2,
      },
      photo: {
        title: '丽江 · 白沙雪山咖啡',
        subtitle: '2026.05.05 · 26.96°N 100.21°E',
        palette: ['#0369a1', '#7dd3fc', '#0c4a6e'] as [string, string, string],
        shape: 'mountain' as const,
      },
    },
  ]

  for (const item of momentDefs) {
    const momentId = generateId('mom')
    const placeId = placeIdMap.get(item.placeKey)!
    await db.insert(moments).values({
      id: momentId,
      spaceId,
      tripId: item.tripId,
      placeId,
      authorId,
      kind: 'moment',
      occurredAt: item.occurredAt,
      dateKey: item.occurredAt.slice(0, 10),
      text: item.text,
      costJson: item.cost ? JSON.stringify(item.cost) : null,
      createdAt: now,
      updatedAt: now,
    })

    const mediaId = generateId('med')
    const r2Key = `spaces/${spaceId}/media/${mediaId}.svg`
    const svgBody = makePostcardSvg(item.photo)
    await bucket.put(r2Key, svgBody, {
      httpMetadata: { contentType: 'image/svg+xml' },
    })

    await db.insert(media).values({
      id: mediaId,
      spaceId,
      momentId,
      authorId,
      r2Key,
      thumbR2Key: r2Key,
      mimeType: 'image/svg+xml',
      width: 800,
      height: 600,
      size: svgBody.length,
      sortOrder: 0,
      createdAt: now,
    })
  }

  // Add sample bills
  await db.insert(bills).values([
    {
      id: generateId('bil'),
      spaceId,
      tripId: trip1Id,
      momentId: null,
      authorId,
      occurredAt: '2025-04-12T20:00:00+08:00',
      dateKey: '2025-04-12',
      kind: 'expense',
      amount: 680,
      currency: 'CNY',
      category: '住宿',
      note: '苏州姑苏区民宿两晚',
      createdAt: now,
    },
    {
      id: generateId('bil'),
      spaceId,
      tripId: trip2Id,
      momentId: null,
      authorId,
      occurredAt: '2026-05-01T12:00:00+08:00',
      dateKey: '2026-05-01',
      kind: 'expense',
      amount: 1860,
      currency: 'CNY',
      category: '交通',
      note: '往返机票与滇西租车',
      createdAt: now,
    },
    {
      id: generateId('bil'),
      spaceId,
      tripId: trip2Id,
      momentId: null,
      authorId,
      occurredAt: '2026-05-03T21:00:00+08:00',
      dateKey: '2026-05-03',
      kind: 'expense',
      amount: 1240,
      currency: 'CNY',
      category: '住宿',
      note: '洱海海景房与白沙小院',
      createdAt: now,
    },
  ])

  return { trips: 2, places: placeDefs.length, moments: momentDefs.length }
}
