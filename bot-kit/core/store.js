// A small memory in the file data.json. store.get('name', usual), store.set('name', value).
import fs from 'node:fs';

export class Store {
  constructor(file = new URL('../data.json', import.meta.url)) {
    this.file = file; this.timer = null; this.data = {};
    if (!fs.existsSync(file)) return;
    try { this.data = JSON.parse(fs.readFileSync(file, 'utf8')); } catch {
      fs.copyFileSync(file, `${file instanceof URL ? file.pathname : file}.broken`);
      console.error('data.json could not be read; it was put aside as data.json.broken.');
    }
  }

  get(name, usual = null) { return Object.hasOwn(this.data, name) ? this.data[name] : usual; }

  set(name, value) {
    if (value === undefined || value === null) delete this.data[name]; else this.data[name] = value;
    this.timer ||= setTimeout(() => this.saveNow(), 1000);
    return value;
  }

  saveNow() {
    clearTimeout(this.timer); this.timer = null;
    const file = this.file instanceof URL ? this.file.pathname : this.file;
    fs.writeFileSync(`${file}.new`, JSON.stringify(this.data, null, 2));   // first beside it: a power cut can't lose everything
    fs.renameSync(`${file}.new`, file);
  }
}
