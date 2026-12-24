import { Fragment, jsx as make, jsxs as makes } from 'react/jsx-runtime';
import { withPictures } from './wrap.js';

export { Fragment };
export const jsx = (type, props, key) => make(type, withPictures(type, props), key);
export const jsxs = (type, props, key) => makes(type, withPictures(type, props), key);
