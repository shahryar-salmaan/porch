// Every icon on the website comes from here, so they all look the same.
// They are from Lucide (lucide.dev), a free open-source icon set used by many
// modern apps. Use: <Icon name="heart" size={20} />. Add a new one to the list below.
import {
  ArrowDown, ArrowLeft, ArrowUp, ArrowUpDown, Rows2, Undo2, Award, Gift, ThumbsUp, ThumbsDown, Store, ShoppingBag, CircleUserRound, Type, Bookmark, BadgeCheck, Ban, Bot, Code, EyeOff, Flame, Gamepad2, Moon, Music, Rocket, Smile, Sparkles, Trophy, Zap, Bell, BellOff, Briefcase, Cake, Camera, Check, ChevronLeft, ChevronRight, CircleCheck, Clock, Copy,
  Crop, Crown, Ellipsis, Eye, FileText, Flag, Globe, GraduationCap, Heart, House, Image, ImagePlay, Info, Laptop, Link,
  Lock, LogOut, MicOff, Phone, PhoneOff, Mail, MailOpen, Map, MapPin, Pin, MessageCircle, Mic, PenLine, Pause, Pencil, Play, Plus, Repeat2,
  Reply, Search, Settings, Shield, ShieldCheck, Smartphone, Sprout, Square, Star, Sticker, Tag, Trash2, UserPlus, UserRound,
  Users, VolumeX, X, Archive, ArchiveRestore, ArrowLeftRight, Banknote, CalendarDays, Circle, CreditCard, Landmark, LayoutGrid, ListChecks, MoonStar, Palette, PiggyBank, Shapes, SquareCheck, StickyNote, Wallet, Download as DownloadIcon, ChartBarBig,
} from 'lucide-react';

// Porch's own: a coin with the little house, and a paper plane that flies straight (PorchIcons.kt has the same)
const own = (...paths) => ({ size, strokeWidth, className, style, fill = 'none', ...rest }) => (
  <svg xmlns="http://www.w3.org/2000/svg" width={size} height={size} viewBox="0 0 24 24" fill={fill} stroke="currentColor" strokeWidth={strokeWidth} strokeLinecap="round" strokeLinejoin="round" className={className} style={style} {...rest}>
    {paths.map((d) => <path key={d} d={d} />)}
  </svg>
);
const PorchCoin = own('M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0Z', 'M8 11.6v3.5a1 1 0 0 0 1 1h6a1 1 0 0 0 1-1v-3.5a1 1 0 0 0-.35-.76l-3-2.55a1 1 0 0 0-1.3 0l-3 2.55a1 1 0 0 0-.35.76z');
const PaperPlane = own('M5.6 4.2 20.2 11.1a1 1 0 0 1 0 1.8L5.6 19.8a1 1 0 0 1-1.4-1.2L6.5 12 4.2 5.4a1 1 0 0 1 1.4-1.2z', 'M6.5 12h6.5');

const icons = {
  home: House,
  homeFilled: [House, true],
  search: Search,
  chat: MessageCircle,
  people: Users,
  bell: Bell,
  bellOff: BellOff,
  settings: Settings,
  shield: Shield,
  idCheck: ShieldCheck,
  heart: Heart,
  heartFilled: [Heart, true],
  comment: MessageCircle,
  repost: Repeat2,
  globe: Globe,
  friends: Users,
  person: UserRound,
  more: Ellipsis,
  plus: Plus,
  image: Image,
  gif: ImagePlay,
  back: ChevronLeft,
  chevron: ChevronRight,
  arrowBack: ArrowLeft,
  arrowUp: ArrowUp,
  down: ArrowDown,
  up: ArrowUp,
  undo: Undo2,
  close: X,
  coins: PorchCoin,
  check: Check,
  checkCircle: CircleCheck,
  verified: BadgeCheck,
  mic: Mic,
  micOff: MicOff,
  call: Phone,
  callEnd: PhoneOff,
  stop: Square,
  send: PaperPlane,
  download: DownloadIcon,
  play: Play,
  soundOff: VolumeX,
  pause: Pause,
  trash: Trash2,
  markRead: MailOpen,
  markUnread: Mail,
  info: Info,
  lock: Lock,
  pin: MapPin,
  pushpin: Pin,
  pinFilled: [Pin, true],
  apps: LayoutGrid,
  rows: Rows2,
  sort: ArrowUpDown,
  note: StickyNote,
  archive: Archive,
  unarchive: ArchiveRestore,
  calendar: CalendarDays,
  left: ChevronLeft,
  right: ChevronRight,
  circle: Circle,
  circleCheck: CircleCheck,
  square: Square,
  squareCheck: SquareCheck,
  checklist: ListChecks,
  palette: Palette,
  wallet: Wallet,
  cash: Banknote,
  bank: Landmark,
  card: CreditCard,
  savings: PiggyBank,
  swap: ArrowLeftRight,
  shapes: Shapes,
  prayer: MoonStar,
  work: Briefcase,
  school: GraduationCap,
  cake: Cake,
  link: Link,
  map: Map,
  phone: Smartphone,
  laptop: Laptop,
  eye: Eye,
  camera: Camera,
  page: FileText,
  crown: Crown,
  bot: Bot,
  award: Award,
  gift: Gift,
  shop: Store,
  thumbUp: ThumbsUp,
  thumbDown: ThumbsDown,
  bag: ShoppingBag,
  frame: CircleUserRound,
  crop: Crop,
  font: Type,
  trophy: Trophy,
  zap: Zap,
  music: Music,
  code: Code,
  gamepad: Gamepad2,
  sparkles: Sparkles,
  flame: Flame,
  rocket: Rocket,
  moon: Moon,
  eyeOff: EyeOff,
  smile: Smile,
  ban: Ban,
  sprout: Sprout,
  pen: PenLine,
  star: Star,
  starFilled: [Star, true],
  sticker: Sticker,
  bookmark: Bookmark,
  bookmarkFilled: [Bookmark, true],
  edit: Pencil,
  reply: Reply,
  copy: Copy,
  flag: Flag,
  clock: Clock,
  tag: Tag,
  leave: LogOut,
  logout: LogOut,
  addPerson: UserPlus,
  poll: ChartBarBig,
};

export function Icon({ name, size = 24, strokeWidth = 1.8, className = '', label, style }) {
  const entry = icons[name] || icons.more;
  const [Svg, filled] = Array.isArray(entry) ? entry : [entry, false];
  return (
    <Svg
      className={`icon ${className}`}
      style={style}
      size={size}
      strokeWidth={strokeWidth}
      fill={filled ? 'currentColor' : 'none'}
      role={label ? 'img' : undefined}
      aria-label={label}
      aria-hidden={label ? undefined : true}
    />
  );
}
