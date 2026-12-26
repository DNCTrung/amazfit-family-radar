import { BaseApp } from '@zeppos/zml/base/base-app'
import { appPlugin } from '@zeppos/zml/2.0/module/messaging/plugin/app'

BaseApp.use(appPlugin)

App(
  BaseApp({
    globalData: {},
    onCreate() {
      this.log('Family Radar watch app created')
    },
    onDestroy() {
      this.log('Family Radar watch app destroyed')
    }
  })
)
