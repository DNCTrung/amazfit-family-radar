import { BaseSideService } from '@zeppos/zml/base/base-side'
import { messagingPlugin } from '@zeppos/zml/2.0/module/messaging/plugin/side'

BaseSideService.use(messagingPlugin)

const DEFAULT_BRIDGE_URL = 'http://127.0.0.1:8765/radar'

function getBridgeUrl() {
  try {
    const saved = settings.settingsStorage.getItem('bridgeUrl')
    if (saved && typeof saved === 'string' && saved.trim().length > 0) {
      return saved.trim()
    }
  } catch (e) {
    // Fallback to default localhost bridge
  }
  return DEFAULT_BRIDGE_URL
}

AppSideService(
  BaseSideService({
    onInit() {
      this.log('Family Radar Side Service initialized')
    },

    onRequest(req, res) {
      if (req && req.method === 'GET_RADAR') {
        this.fetchRadarData(res)
      }
    },

    async fetchRadarData(res) {
      const url = getBridgeUrl()
      try {
        const response = await fetch({
          url,
          method: 'GET',
          headers: {
            Accept: 'application/json'
          }
        })

        let data = response.body
        if (typeof data === 'string') {
          data = JSON.parse(data)
        }
        res(null, {
          ok: true,
          data: data || { scanning: false, members: [] }
        })
      } catch (err) {
        res(null, {
          ok: false,
          error: (err && err.message) ? err.message : 'Khong ket noi duoc app dien thoai (127.0.0.1:8765)'
        })
      }
    },

    onRun() {},
    onDestroy() {}
  })
)
