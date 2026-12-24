import { Fragment, jsxDEV as make } from 'react/jsx-dev-runtime';
import { withPictures } from './wrap.js';

export { Fragment };
export const jsxDEV = (type, props, ...rest) => make(type, withPictures(type, props), ...rest);
