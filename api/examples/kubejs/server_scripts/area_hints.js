// 放入 kubejs/server_scripts，需允许脚本访问联动类。
PlayerEvents.loggedIn(event => {
    const areas = Java.loadClass('areahint.api.v1.AreaScripts')
    const here = areas.player(String(event.player.uuid))
    if (here.get('status') === 'READY') {
        event.player.tell(String(here.get('displayName')))
    } else {
        // 旧版脚本接口仅提供 status，兼容缺少诊断编号的旧服务端。
        const code = here.get('code') || here.get('status')
        console.warn('[Areas Hint] ' + String(code))
    }
})
