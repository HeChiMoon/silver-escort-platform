import jsQR from 'jsqr'
import { choosePhoto, isWeixin } from '../api/http'

export const isCustodyCode = (value: string) => /^\d{6}$/.test(value)

async function scanImage(): Promise<string | undefined> {
  const path = await choosePhoto()
  if (!path) return undefined
  const image = await new Promise<HTMLImageElement>((resolve, reject) => {
    const element = new Image()
    element.onload = () => resolve(element)
    element.onerror = () => reject(new Error('无法打开扫码照片'))
    element.src = path
  })
  const scale = Math.min(1, 1200 / Math.max(image.naturalWidth, image.naturalHeight))
  const canvas = document.createElement('canvas')
  canvas.width = Math.max(1, Math.round(image.naturalWidth * scale))
  canvas.height = Math.max(1, Math.round(image.naturalHeight * scale))
  const context = canvas.getContext('2d')
  if (!context) throw new Error('此浏览器不支持识别二维码，请手动输码')
  context.drawImage(image, 0, 0, canvas.width, canvas.height)
  const result = jsQR(context.getImageData(0, 0, canvas.width, canvas.height).data, canvas.width, canvas.height)
  if (!result) throw new Error('未识别到二维码，请重新拍摄或手动输码')
  return result.data
}

export async function scanCode() {
  const value = isWeixin()
    ? await new Promise<string | undefined>((resolve, reject) => uni.scanCode({
      scanType: ['qrCode', 'barCode'],
      success: result => resolve(result.result),
      fail: error => error.errMsg.includes('cancel') ? resolve(undefined) : reject(new Error('扫码失败，请手动输码')),
    }))
    : await scanImage()
  if (value === undefined) return undefined
  const code = value.trim()
  if (!isCustodyCode(code)) throw new Error('扫码内容不是 6 位数字核销码')
  return code
}
