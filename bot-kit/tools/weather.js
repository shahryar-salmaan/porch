// "Will it rain in Sylhet?" From open-meteo.com: free, no account needed.
import { weather } from '../commands/weather.js';

export default {
  name: 'weather',
  about: 'The weather now and today in a city.',
  takes: { city: { type: 'string' } },
  needs: ['city'],
  run: (ctx, { city }) => weather(city),
};
