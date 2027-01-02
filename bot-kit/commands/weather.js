// Weather from open-meteo.com: free, no account needed.
const SKY = [[0, '☀️ Clear'], [2, '🌤️ Mostly clear'], [3, '☁️ Cloudy'], [48, '🌫️ Fog'], [57, '🌦️ Drizzle'], [67, '🌧️ Rain'], [77, '❄️ Snow'], [82, '🌧️ Showers'], [99, '⛈️ Thunderstorm']];
async function get(url) {
  const response = await fetch(url, { signal: AbortSignal.timeout(15000) });
  if (!response.ok) throw new Error('Weather service unavailable');
  const data = await response.json();
  if (!data || data.error) throw new Error('Invalid weather response');
  return data;
}

export default {
  name: 'weather',
  about: 'Weather in any city',
  usage: 'weather Dhaka',
  cooldown: 5,
  async run(ctx) {
    let city = ctx.text;
    if (!city && ctx.chat) city = (await ctx.ask('Which city?'))?.text;   // asks, and waits for the answer
    if (!city) return;
    await ctx.typing();
    await ctx.reply(await weather(city));
  },
};

/** The words about it; the AI's tool uses them too. */
export async function weather(city) {
  const place = (await get(`https://geocoding-api.open-meteo.com/v1/search?count=1&name=${encodeURIComponent(city)}`)).results?.[0];
  if (!place) return `I can't find "${city}".`;
  const { current: now, daily: day } = await get(`https://api.open-meteo.com/v1/forecast?latitude=${place.latitude}&longitude=${place.longitude}&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max&forecast_days=1&timezone=auto`);
  const sky = SKY.find(([code]) => now.weather_code <= code)?.[1] || '';
  return `${place.name}, ${place.country}\n${sky}, ${Math.round(now.temperature_2m)}°C (feels like ${Math.round(now.apparent_temperature)}°)\n`
    + `Today ${Math.round(day.temperature_2m_min[0])}° to ${Math.round(day.temperature_2m_max[0])}°, rain ${day.precipitation_probability_max[0] ?? 0}%, humidity ${now.relative_humidity_2m}%`;
}
