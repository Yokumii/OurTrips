import exifr from 'exifr'

export interface ExtractedPhotoMeta {
  latitude?: number
  longitude?: number
  takenAt?: string
  width: number
  height: number
  cleanFile: File
  thumbFile?: File
}

function toLocalIso(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0')
  const tzMin = -date.getTimezoneOffset()
  const sign = tzMin >= 0 ? '+' : '-'
  const abs = Math.abs(tzMin)
  const tz = `${sign}${pad(Math.floor(abs / 60))}:${pad(abs % 60)}`
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}${tz}`
}

async function canvasToFile(
  canvas: HTMLCanvasElement,
  name: string,
  mimeType: string,
  quality: number,
): Promise<File> {
  return new Promise((resolve, reject) => {
    canvas.toBlob(
      (blob) => {
        if (!blob) {
          reject(new Error('图片转码失败'))
          return
        }
        resolve(new File([blob], name, { type: blob.type || mimeType }))
      },
      mimeType,
      quality,
    )
  })
}

/**
 * Extracts EXIF GPS & timestamp in the browser, then re-encodes via Canvas to:
 * 1) Strip raw EXIF GPS from the uploaded file for privacy
 * 2) Compress large camera photos to <= 2048px WebP/JPEG
 * 3) Generate a crisp 192px square thumbnail for map pins
 */
export async function preparePhotoForUpload(file: File): Promise<ExtractedPhotoMeta> {
  let latitude: number | undefined
  let longitude: number | undefined
  let takenAt: string | undefined

  try {
    const exif = await exifr.parse(file, {
      gps: true,
      pick: ['DateTimeOriginal', 'CreateDate', 'latitude', 'longitude'],
    })
    if (exif) {
      if (typeof exif.latitude === 'number' && typeof exif.longitude === 'number') {
        latitude = Number(exif.latitude.toFixed(6))
        longitude = Number(exif.longitude.toFixed(6))
      }
      const rawDate = exif.DateTimeOriginal ?? exif.CreateDate
      if (rawDate instanceof Date && !Number.isNaN(rawDate.getTime())) {
        takenAt = toLocalIso(rawDate)
      }
    }
  } catch {
    // Non-EXIF images (PNG/WebP/screenshots) gracefully continue
  }

  // SVG files don't need canvas re-encoding
  if (file.type === 'image/svg+xml') {
    return { latitude, longitude, takenAt, width: 800, height: 600, cleanFile: file }
  }

  const bitmap = await createImageBitmap(file)
  const maxDim = 2048
  const scale = Math.min(1, maxDim / Math.max(bitmap.width, bitmap.height))
  const width = Math.max(1, Math.round(bitmap.width * scale))
  const height = Math.max(1, Math.round(bitmap.height * scale))

  const mainCanvas = document.createElement('canvas')
  mainCanvas.width = width
  mainCanvas.height = height
  const mainCtx = mainCanvas.getContext('2d')
  mainCtx?.drawImage(bitmap, 0, 0, width, height)

  const targetMime = file.type === 'image/png' ? 'image/png' : 'image/jpeg'
  const cleanFile = await canvasToFile(mainCanvas, 'photo.jpg', targetMime, 0.86)

  // Square 480px cover thumbnail (sharp on mobile @3x grids & map photo pins)
  const thumbSize = 480
  const thumbCanvas = document.createElement('canvas')
  thumbCanvas.width = thumbSize
  thumbCanvas.height = thumbSize
  const thumbCtx = thumbCanvas.getContext('2d')
  if (thumbCtx) {
    const side = Math.min(bitmap.width, bitmap.height)
    const sx = (bitmap.width - side) / 2
    const sy = (bitmap.height - side) / 2
    thumbCtx.drawImage(bitmap, sx, sy, side, side, 0, 0, thumbSize, thumbSize)
  }
  const thumbFile = await canvasToFile(thumbCanvas, 'thumb.webp', 'image/webp', 0.82)
  bitmap.close()

  return {
    latitude,
    longitude,
    takenAt,
    width,
    height,
    cleanFile,
    thumbFile,
  }
}
