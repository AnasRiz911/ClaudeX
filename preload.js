const { contextBridge, ipcRenderer } = require('electron');
const inv = (c, ...a) => ipcRenderer.invoke(c, ...a);
const on = (c, f) => ipcRenderer.on(c, (_, d) => f(d));
contextBridge.exposeInMainWorld('api', {
  list: () => inv('list'), add: n => inv('add', n), remove: id => inv('remove', id),
  patch: (id, p) => inv('patch', id, p), show: id => inv('show', id),
  pick: () => inv('pick'), compose: o => inv('compose', o), info: () => inv('info'),
  checkUpdate: () => inv('update:check'), install: () => inv('update:install'),
  onState: f => on('state', f), onUpdate: f => on('update', f), onView: f => on('view', f)
});
