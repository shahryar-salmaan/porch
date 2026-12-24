/** "New task" and the others on the Apps page: the app looks here once it is ready and starts a new one. */
let app = null;
export const startIn = (which) => { app = which; };
export const startsHere = (which) => { const yes = app === which; if (yes) app = null; return yes; };
