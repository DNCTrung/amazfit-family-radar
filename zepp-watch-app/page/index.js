import { createWidget, deleteWidget, widget, align, text_style, prop } from '@zos/ui'
import { setPageBrightTime, resetPageBrightTime } from '@zos/display'
import { Vibrator, VIBRATOR_SCENE_NOTIFICATION } from '@zos/sensor'
import { BasePage } from '@zeppos/zml/base/base-page'
import { pagePlugin } from '@zeppos/zml/2.0/module/messaging/plugin/page'

BasePage.use(pagePlugin)

const SCREEN = 454
const CX = 227
const CY = 227
const ARROW_SIZE = 44
const HALF_ARROW = 22
const MAX_RADAR_ARROWS = 6
const POLL_INTERVAL_MS = 2000

const MEMBER_PALETTE = [
  { img: 'arrow_green.png', color: 0x22c55e },
  { img: 'arrow_cyan.png', color: 0x38bdf8 },
  { img: 'arrow_orange.png', color: 0xff6b2c },
  { img: 'arrow_yellow.png', color: 0xfacc15 },
  { img: 'arrow_purple.png', color: 0xc084fc },
  { img: 'arrow_pink.png', color: 0xf472b6 }
]

const DEMO_MEMBERS = [
  { id: 'd1', name: 'Be An', dist: 3.8, rssi: -69, zone: 'NEAR', trend: 'APPROACHING', angle: 30, ago: 1 },
  { id: 'd2', name: 'Me', dist: 8.5, rssi: -81, zone: 'MIDDLE', trend: 'STEADY', angle: 125, ago: 2 },
  { id: 'd3', name: 'Bo', dist: 16.2, rssi: -91, zone: 'FAR', trend: 'RECEDING', angle: 230, ago: 3 },
  { id: 'd4', name: 'Ba Noi', dist: -1, rssi: 0, zone: 'LOST', trend: 'STEADY', angle: 315, ago: 25 }
]

function clamp(val, min, max) {
  return Math.max(min, Math.min(max, val))
}

function shortLabel(member) {
  const rawName = (member.name || 'Thanh vien').trim()
  const name = rawName.length > 9 ? rawName.slice(0, 8) + '.' : rawName
  if (member.zone === 'LOST') {
    return `${name} MAT`
  }
  if (member.dist == null || member.dist < 0) {
    return `${name} ?`
  }
  const distInt = member.dist < 10 ? member.dist.toFixed(1) : Math.round(member.dist).toString()
  const trendChar = member.trend === 'APPROACHING' ? '▲' : member.trend === 'RECEDING' ? '▼' : ''
  return `${name} ${distInt}m${trendChar}`
}

function mapDistanceToRadius(member) {
  if (member.zone === 'LOST' || member.dist == null || member.dist < 0) {
    return 152
  }
  // Map 1m..22m smoothly into radar radius 54px..148px
  const norm = clamp((member.dist - 1.0) / 21.0, 0, 1)
  return Math.round(54 + norm * 94)
}

Page(
  BasePage({
    state: {
      mode: 'RADAR', // 'RADAR' | 'LIST'
      demoMode: false,
      connected: false,
      scanning: false,
      statusMsg: 'Dang ket noi DT...',
      members: [],
      dynamicWidgets: [],
      pollTimer: null,
      inFlight: false,
      lastAlertZones: {}
    },

    onInit() {
      try {
        setPageBrightTime({ brightTime: 120 })
      } catch (e) {}
      this.vibrator = new Vibrator()
    },

    build() {
      this.drawStaticBackground()
      this.renderDynamicLayer()
      this.fetchRadarOnce()
      this.state.pollTimer = setInterval(() => {
        if (!this.state.demoMode) {
          this.fetchRadarOnce()
        }
      }, POLL_INTERVAL_MS)
    },

    onDestroy() {
      if (this.state.pollTimer) {
        clearInterval(this.state.pollTimer)
        this.state.pollTimer = null
      }
      try {
        if (this.vibrator) this.vibrator.stop()
      } catch (e) {}
      try {
        resetPageBrightTime()
      } catch (e) {}
    },

    drawStaticBackground() {
      // AMOLED black backdrop
      createWidget(widget.FILL_RECT, {
        x: 0,
        y: 0,
        w: SCREEN,
        h: SCREEN,
        color: 0x000000
      })

      // Outer radar ring (r = 186)
      createWidget(widget.ARC, {
        x: CX - 186,
        y: CY - 186,
        w: 372,
        h: 372,
        start_angle: 0,
        end_angle: 360,
        color: 0x1e293b,
        line_width: 2
      })

      // Middle radar ring (r = 128)
      createWidget(widget.ARC, {
        x: CX - 128,
        y: CY - 128,
        w: 256,
        h: 256,
        start_angle: 0,
        end_angle: 360,
        color: 0x1e293b,
        line_width: 2
      })

      // Inner NEAR zone ring (r = 68)
      createWidget(widget.ARC, {
        x: CX - 68,
        y: CY - 68,
        w: 136,
        h: 136,
        start_angle: 0,
        end_angle: 360,
        color: 0x14532d,
        line_width: 2
      })

      // Top header status text
      this.headerText = createWidget(widget.TEXT, {
        x: 67,
        y: 18,
        w: 320,
        h: 32,
        color: 0xf8fafc,
        text_size: 22,
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text_style: text_style.ELLIPSIS,
        text: 'FAMILY RADAR'
      })

      this.subHeaderText = createWidget(widget.TEXT, {
        x: 67,
        y: 48,
        w: 320,
        h: 24,
        color: 0x94a3b8,
        text_size: 16,
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text_style: text_style.ELLIPSIS,
        text: 'Dang ket noi DT...'
      })

      // Bottom Mode Toggle Button (Radar <-> List)
      this.btnMode = createWidget(widget.BUTTON, {
        x: 112,
        y: 386,
        w: 110,
        h: 44,
        radius: 22,
        normal_color: 0x202734,
        press_color: 0x334155,
        text_size: 18,
        color: 0xf8fafc,
        text: 'Danh sach',
        click_func: () => {
          this.state.mode = this.state.mode === 'RADAR' ? 'LIST' : 'RADAR'
          this.btnMode.setProperty(
            prop.TEXT,
            this.state.mode === 'RADAR' ? 'Danh sach' : 'Radar'
          )
          this.renderDynamicLayer()
        }
      })

      // Bottom Demo / Live Toggle Button
      this.btnDemo = createWidget(widget.BUTTON, {
        x: 232,
        y: 386,
        w: 110,
        h: 44,
        radius: 22,
        normal_color: 0xff6b2c,
        press_color: 0xd95018,
        text_size: 18,
        color: 0xffffff,
        text: 'Xem Demo',
        click_func: () => {
          this.state.demoMode = !this.state.demoMode
          if (this.state.demoMode) {
            this.state.members = DEMO_MEMBERS
            this.state.statusMsg = 'Che do Demo (4 mui ten)'
          } else {
            this.state.members = []
            this.state.statusMsg = 'Dang ket noi DT...'
            this.fetchRadarOnce()
          }
          this.renderDynamicLayer()
        }
      })
    },

    clearDynamicWidgets() {
      for (let i = 0; i < this.state.dynamicWidgets.length; i++) {
        try {
          deleteWidget(this.state.dynamicWidgets[i])
        } catch (e) {}
      }
      this.state.dynamicWidgets = []
    },

    addDynamic(type, props) {
      const w = createWidget(type, props)
      this.state.dynamicWidgets.push(w)
      return w
    },

    renderDynamicLayer() {
      this.clearDynamicWidgets()

      const members = this.state.members || []
      const count = members.length
      const titleText = this.state.demoMode
        ? `DEMO RADAR (${count})`
        : `RADAR (${count} NGUOI)`

      try {
        this.headerText.setProperty(prop.TEXT, titleText)
        this.subHeaderText.setProperty(prop.TEXT, this.state.statusMsg)
        this.btnDemo.setProperty(prop.TEXT, this.state.demoMode ? 'Ve Live' : 'Xem Demo')
        this.btnMode.setProperty(prop.TEXT, this.state.mode === 'RADAR' ? 'Danh sach' : 'Radar')
      } catch (e) {}

      if (this.state.mode === 'LIST') {
        this.renderListView(members)
      } else {
        this.renderRadarView(members)
      }
    },

    renderRadarView(members) {
      // Center "YOU" dot on T-Rex 2 radar
      this.addDynamic(widget.CIRCLE, {
        center_x: CX,
        center_y: CY,
        radius: 10,
        color: 0xff6b2c
      })

      if (!members.length) {
        this.addDynamic(widget.TEXT, {
          x: 60,
          y: 170,
          w: 334,
          h: 110,
          color: 0x94a3b8,
          text_size: 20,
          align_h: align.CENTER_H,
          align_v: align.CENTER_V,
          text_style: text_style.WRAP,
          text: 'Mo app Family Radar tren dien thoai & bat RADAR.\nHoac bam "Xem Demo".'
        })
        return
      }

      const visible = members.slice(0, MAX_RADAR_ARROWS)
      const count = visible.length

      for (let i = 0; i < count; i++) {
        const m = visible[i]
        const palette = MEMBER_PALETTE[i % MEMBER_PALETTE.length]
        const isLost = m.zone === 'LOST'
        const arrowSrc = isLost ? 'arrow_lost.png' : palette.img
        const labelColor = isLost ? 0xef4444 : palette.color

        // Angle in degrees (0 = 12 o'clock, clockwise)
        const deg = typeof m.angle === 'number'
          ? m.angle
          : Math.round((i * 360) / count + 30) % 360
        const rad = (deg * Math.PI) / 180

        const radius = mapDistanceToRadius(m)
        const ax = Math.round(CX + radius * Math.sin(rad))
        const ay = Math.round(CY - radius * Math.cos(rad))

        // Directional Arrow Sprite rotated smoothly to point outward along member's angle
        this.addDynamic(widget.IMG, {
          x: ax - HALF_ARROW,
          y: ay - HALF_ARROW,
          w: ARROW_SIZE,
          h: ARROW_SIZE,
          pos_x: 0,
          pos_y: 0,
          center_x: HALF_ARROW,
          center_y: HALF_ARROW,
          angle: deg,
          src: arrowSrc
        })

        // Member Name + Distance label positioned safely near arrow without leaving round screen
        const labelW = 136
        const labelH = 26
        const offsetY = ay < CY ? -36 : 24
        const lx = clamp(Math.round(ax - labelW / 2), 42, SCREEN - 42 - labelW)
        const ly = clamp(Math.round(ay + offsetY), 76, 354)

        // Subtle dark pill behind label so text stays legible over radar rings
        this.addDynamic(widget.FILL_RECT, {
          x: lx,
          y: ly,
          w: labelW,
          h: labelH,
          radius: 8,
          color: 0x111827
        })

        this.addDynamic(widget.TEXT, {
          x: lx + 4,
          y: ly,
          w: labelW - 8,
          h: labelH,
          color: labelColor,
          text_size: 17,
          align_h: align.CENTER_H,
          align_v: align.CENTER_V,
          text_style: text_style.ELLIPSIS,
          text: shortLabel(m)
        })
      }
    },

    renderListView(members) {
      if (!members.length) {
        this.addDynamic(widget.TEXT, {
          x: 60,
          y: 170,
          w: 334,
          h: 100,
          color: 0x94a3b8,
          text_size: 20,
          align_h: align.CENTER_H,
          align_v: align.CENTER_V,
          text_style: text_style.WRAP,
          text: 'Chua co du lieu thanh vien.'
        })
        return
      }

      const visible = members.slice(0, 5)
      let y = 84
      for (let i = 0; i < visible.length; i++) {
        const m = visible[i]
        const palette = MEMBER_PALETTE[i % MEMBER_PALETTE.length]
        const isLost = m.zone === 'LOST'
        const color = isLost ? 0xef4444 : palette.color

        this.addDynamic(widget.FILL_RECT, {
          x: 48,
          y,
          w: 358,
          h: 52,
          radius: 12,
          color: 0x171c24
        })

        this.addDynamic(widget.CIRCLE, {
          center_x: 70,
          center_y: y + 26,
          radius: 8,
          color
        })

        this.addDynamic(widget.TEXT, {
          x: 88,
          y: y + 4,
          w: 170,
          h: 26,
          color: 0xf8fafc,
          text_size: 20,
          align_h: align.LEFT,
          align_v: align.CENTER_V,
          text_style: text_style.ELLIPSIS,
          text: m.name || 'Thanh vien'
        })

        const sub = isLost
          ? 'Mat tin hieu BLE'
          : `RSSI ${m.rssi || 0} dBm • ${m.zone || ''}`

        this.addDynamic(widget.TEXT, {
          x: 88,
          y: y + 28,
          w: 200,
          h: 20,
          color: 0x94a3b8,
          text_size: 14,
          align_h: align.LEFT,
          align_v: align.CENTER_V,
          text_style: text_style.ELLIPSIS,
          text: sub
        })

        const rightLabel = isLost
          ? 'MAT'
          : m.dist >= 0
            ? `${m.dist.toFixed(1)}m`
            : '--'

        this.addDynamic(widget.TEXT, {
          x: 290,
          y: y + 6,
          w: 106,
          h: 40,
          color,
          text_size: 22,
          align_h: align.RIGHT,
          align_v: align.CENTER_V,
          text: rightLabel
        })

        y += 58
      }
    },

    checkWatchVibration(members) {
      let shouldBuzz = false
      for (let i = 0; i < members.length; i++) {
        const m = members[i]
        const prev = this.state.lastAlertZones[m.id]
        if (prev && prev !== m.zone && (m.zone === 'NEAR' || m.zone === 'LOST')) {
          shouldBuzz = true
        }
        this.state.lastAlertZones[m.id] = m.zone
      }
      if (shouldBuzz && this.vibrator) {
        try {
          this.vibrator.stop()
          this.vibrator.setMode(VIBRATOR_SCENE_NOTIFICATION)
          this.vibrator.start()
        } catch (e) {}
      }
    },

    fetchRadarOnce() {
      if (this.state.inFlight || this.state.demoMode) return
      this.state.inFlight = true

      this.request({ method: 'GET_RADAR' })
        .then((res) => {
          this.state.inFlight = false
          if (this.state.demoMode) return

          if (res && res.ok && res.data) {
            this.state.connected = true
            this.state.scanning = !!res.data.scanning
            this.state.members = Array.isArray(res.data.members) ? res.data.members : []
            this.state.statusMsg = this.state.scanning
              ? 'Dang quet BLE truc tiep'
              : 'Hay bat RADAR tren DT'
            this.checkWatchVibration(this.state.members)
          } else {
            this.state.connected = false
            this.state.statusMsg = 'Chua mo app Family Radar tren DT'
          }
          this.renderDynamicLayer()
        })
        .catch(() => {
          this.state.inFlight = false
          if (this.state.demoMode) return
          this.state.connected = false
          this.state.statusMsg = 'Mat ket noi Zepp / DT'
          this.renderDynamicLayer()
        })
    }
  })
)
