-- Short Fuse (198): the ring stood away from the picture with an empty strip between them (the owner saw it, 2 Jan 2027).
-- The same drawing, its ring now right against the picture; the light runs round it, the anger mark beats and the "!" shakes.
-- Apps from before those two movements show them still. Safe to run again.
update public.shop_items set art = '[
  {"d":"M8.6 50a41.4 41.4 0 1 0 82.8 0a41.4 41.4 0 1 0 -82.8 0Z","s":"#090612","w":4},
  {"d":"M8.9 50a41.1 41.1 0 1 0 82.2 0a41.1 41.1 0 1 0 -82.2 0Z","s":["#FF0000","#68000F","#FF1420"],"w":1.8},
  {"d":"M8.6 46.55Q12.05 12.91 45.69 8.6M55.17 91.4Q87.09 87.09 91.4 54.31M10.33 55.17Q15.5 82.78 37.92 87.95","s":"#FF1015","w":1.2,"m":"spin"},
  {"d":"M67.66 8.58Q74.65 19.59 62.7 24.81L60.82 21.27Q69.24 17.93 64.13 10.46Z","f":"#FF1015","s":"#090612","w":1.55,"m":"throb","q":[76,20]},
  {"d":"M87.42 11.66Q76.41 18.65 71.19 6.7L74.73 4.82Q78.07 13.24 85.54 8.13Z","f":"#FF1015","s":"#090612","w":1.55,"m":"throb","q":[76,20]},
  {"d":"M84.34 31.42Q77.35 20.41 89.3 15.19L91.18 18.73Q82.76 22.07 87.87 29.54Z","f":"#FF1015","s":"#090612","w":1.55,"m":"throb","q":[76,20]},
  {"d":"M64.58 28.34Q75.59 21.35 80.81 33.3L77.27 35.18Q73.93 26.76 66.46 31.87Z","f":"#FF1015","s":"#090612","w":1.55,"m":"throb","q":[76,20]},
  {"d":"M2.4 81a12.6 12.6 0 1 0 25.2 0a12.6 12.6 0 1 0 -25.2 0ZM23 74L31 71L26 80Z","f":"#090612","s":"#090612","w":1.7,"m":"shake","q":[15,81]},
  {"d":"M3.1 81a11.9 11.9 0 1 0 23.8 0a11.9 11.9 0 1 0 -23.8 0ZM22 80L29 73L21 75Z","f":"#FFFFFF","m":"shake","q":[15,81]},
  {"d":"M10 73L14 72L17 83L14.6 83.8ZM14.6 86.5a2 2 0 1 0 4 0a2 2 0 1 0 -4 0Z","f":"#090612","m":"shake","q":[15,81]}
]' where id = 'shortfuse';
