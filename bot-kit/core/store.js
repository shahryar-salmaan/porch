// A small memory in the file data.json. store.get('name', usual), store.set('name', value).
import fs from 'node:fs';
import { fileURLToPath } from 'node:url';

export class Store {
  constructor(file = new URL('../data.json', import.meta.url)) {
    this.file = file instanceof URL ? fileURLToPath(file) : file; this.timer = null; this.data = {};
    if (!fs.existsSync(this.file)) return;
    try { this.data = JSON.parse(fs.readFileSync(this.file, 'utf8')); } catch {
      fs.copyFileSync(this.file, `${this.file}.broken`);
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
    fs.writeFileSync(`${this.file}.new`, JSON.stringify(this.data, null, 2));   // first beside it: a power cut can't lose everything
    fs.renameSync(`${this.file}.new`, this.file);
  }
}
