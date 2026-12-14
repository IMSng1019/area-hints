// 放入 kubejs/server_scripts，需允许脚本访问联动类。
PlayerEvents.loggedIn(event => {
    const areas = Java.loadClass('areahint.api.v1.AreaScripts')
    const here = areas.player(String(event.player.uuid))
    if (here.get('status') === 'READY') {
        event.player.tell(String(here.get('displayName')))
    }
})
