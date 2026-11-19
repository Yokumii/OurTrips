import { getDistanceKm } from '../../shared/geo.ts'

interface CityAnchor {
  province: string
  city: string
  lat: number
  lng: number
}

// Built-in fast offline fallback for major cities (zero external latency, works offline)
const KNOWN_CITIES: readonly CityAnchor[] = [
  { province: '北京市', city: '北京市', lat: 39.9042, lng: 116.4074 },
  { province: '上海市', city: '上海市', lat: 31.2304, lng: 121.4737 },
  { province: '天津市', city: '天津市', lat: 39.0842, lng: 117.2009 },
  { province: '重庆市', city: '重庆市', lat: 29.563, lng: 106.5516 },
  { province: '江苏省', city: '南京市', lat: 32.0603, lng: 118.7969 },
  { province: '江苏省', city: '苏州市', lat: 31.2989, lng: 120.5853 },
  { province: '江苏省', city: '无锡市', lat: 31.4912, lng: 120.3119 },
  { province: '江苏省', city: '徐州市', lat: 34.2044, lng: 117.2859 },
  { province: '浙江省', city: '杭州市', lat: 30.2741, lng: 120.1551 },
  { province: '浙江省', city: '宁波市', lat: 29.8683, lng: 121.544 },
  { province: '浙江省', city: '嘉兴市', lat: 30.7539, lng: 120.7585 },
  { province: '安徽省', city: '合肥市', lat: 31.8206, lng: 117.2272 },
  { province: '安徽省', city: '黄山市', lat: 29.7147, lng: 118.3375 },
  { province: '福建省', city: '厦门市', lat: 24.4798, lng: 118.0894 },
  { province: '福建省', city: '福州市', lat: 26.0745, lng: 119.2965 },
  { province: '福建省', city: '泉州市', lat: 24.8741, lng: 118.6757 },
  { province: '广东省', city: '广州市', lat: 23.1291, lng: 113.2644 },
  { province: '广东省', city: '深圳市', lat: 22.5431, lng: 114.0579 },
  { province: '广东省', city: '珠海市', lat: 22.2707, lng: 113.5767 },
  { province: '四川省', city: '成都市', lat: 30.5728, lng: 104.0668 },
  { province: '云南省', city: '昆明市', lat: 25.0389, lng: 102.7183 },
  { province: '云南省', city: '大理白族自治州', lat: 25.6065, lng: 100.2676 },
  { province: '云南省', city: '丽江市', lat: 26.8721, lng: 100.233 },
  { province: '陕西省', city: '西安市', lat: 34.3416, lng: 108.9398 },
  { province: '湖北省', city: '武汉市', lat: 30.5928, lng: 114.3055 },
  { province: '湖南省', city: '长沙市', lat: 28.2282, lng: 112.9388 },
  { province: '山东省', city: '青岛市', lat: 36.0671, lng: 120.3826 },
  { province: '山东省', city: '济南市', lat: 36.6512, lng: 117.1201 },
  { province: '辽宁省', city: '大连市', lat: 38.914, lng: 121.6147 },
  { province: '辽宁省', city: '沈阳市', lat: 41.8057, lng: 123.4315 },
  { province: '黑龙江省', city: '哈尔滨市', lat: 45.8038, lng: 126.5349 },
  { province: '海南省', city: '三亚市', lat: 18.2528, lng: 109.5119 },
  { province: '西藏自治区', city: '拉萨市', lat: 29.65, lng: 91.1 },
  { province: '新疆维吾尔自治区', city: '乌鲁木齐市', lat: 43.8256, lng: 87.6168 },
  { province: '香港特别行政区', city: '香港', lat: 22.3193, lng: 114.1694 },
  { province: '日本', city: '东京', lat: 35.6762, lng: 139.6503 },
  { province: '日本', city: '京都', lat: 35.0116, lng: 135.7681 },
  { province: '日本', city: '大阪', lat: 34.6937, lng: 135.5023 },
]

export async function lookupDivision(
  latitude: number,
  longitude: number,
): Promise<{ province: string; city: string; district: string }> {
  // Fast nearest-city heuristic within 55 km first
  let nearest: CityAnchor | undefined
  let minDist = 55
  for (const anchor of KNOWN_CITIES) {
    const d = getDistanceKm([longitude, latitude], [anchor.lng, anchor.lat])
    if (d < minDist) {
      minDist = d
      nearest = anchor
    }
  }
  if (nearest) {
    return { province: nearest.province, city: nearest.city, district: '' }
  }

  // Fallback to free BigDataCloud reverse geocode (no API key required)
  try {
    const res = await fetch(
      `https://api.bigdatacloud.net/data/reverse-geocode-client?latitude=${latitude}&longitude=${longitude}&localityLanguage=zh`,
      { headers: { 'User-Agent': 'OurTrips/0.1' } },
    )
    if (res.ok) {
      const data = (await res.json()) as {
        principalSubdivision?: string
        city?: string
        locality?: string
        countryName?: string
      }
      return {
        province: data.principalSubdivision || data.countryName || '',
        city: data.city || data.locality || data.principalSubdivision || '',
        district: data.locality && data.locality !== data.city ? data.locality : '',
      }
    }
  } catch {
    // ignore network failure
  }
  return { province: '', city: '', district: '' }
}
