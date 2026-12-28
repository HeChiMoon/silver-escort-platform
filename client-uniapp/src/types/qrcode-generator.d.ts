declare module 'qrcode-generator' {
  interface QrCode { addData(value: string): void; make(): void; getModuleCount(): number; isDark(row: number, column: number): boolean }
  function qrcode(typeNumber: number, errorCorrectionLevel: string): QrCode
  export default qrcode
}
