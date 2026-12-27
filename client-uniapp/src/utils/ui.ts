export const openOrder = (id: number) => uni.navigateTo({ url: `/pages/order/detail?id=${id}` })
export const notify = (title: string) => uni.showToast({ title, icon: 'none', duration: 2200 })
export const confirmAction = (title: string, content: string) => new Promise<boolean>(resolve => uni.showModal({
  title, content, success: result => resolve(result.confirm), fail: () => resolve(false),
}))
