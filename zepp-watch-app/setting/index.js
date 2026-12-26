AppSettingsPage({
  build(props) {
    return View(
      {
        style: {
          padding: '16px'
        }
      },
      [
        Text(
          {
            style: {
              fontSize: '18px',
              fontWeight: 'bold',
              marginBottom: '8px'
            }
          },
          'Amazfit Family Radar (T-Rex 2)'
        ),
        Text(
          {
            style: {
              fontSize: '13px',
              color: '#666666',
              marginBottom: '14px'
            }
          },
          'Ung dung tren T-Rex 2 lay du lieu truc tiep tu app Android Amazfit Family Radar dang chay tren cung dien thoai (hoan toan offline qua cong 8765).'
        ),
        TextInput({
          label: 'Dia chi cau noi noi bo (mac dinh: http://127.0.0.1:8765/radar)',
          settingsKey: 'bridgeUrl',
          placeholder: 'http://127.0.0.1:8765/radar'
        })
      ]
    )
  }
})
