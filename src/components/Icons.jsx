// Every icon on the website comes from here, so they all look the same.
// They are from Lucide (lucide.dev), a free open-source icon set used by many
// modern apps. Use: <Icon name="heart" size={20} />. Add a new one to the list below.
import {
  CircleAlert,
  ArrowDown, ArrowLeft, ArrowUp, ArrowUpDown, Rows2, Undo2, Award, Gift, ThumbsUp, ThumbsDown, Store, ShoppingBag, CircleUserRound, Type, BadgeCheck, Ban, Bot, Code, EyeOff, Flame, Gamepad2, Moon, Music, Rocket, Smile, Sparkles, Trophy, Zap, Bell, BellOff, Briefcase, Cake, Camera, Check, ChevronLeft, ChevronRight, CircleCheck, Clock, Timer, Copy,
  RotateCw, Crop, Crown, Ellipsis, Eye, FileText, Flag, Globe, GraduationCap, House, Image, ImagePlay, Info, Laptop, Link,
  Lock, LogOut, MicOff, Phone, PhoneOff, Mail, MailOpen, Map, MapPin, Pin, MessageCircle, Mic, PenLine, Pause, Pencil, Play, Plus, 
  Reply, Search, Settings, Shield, ShieldCheck, Smartphone, Sprout, Square, Star, Sticker, Tag, Trash2, UserPlus, UserRound,
  Users, VolumeX, Volume2, X, Archive, ArchiveRestore, ArrowLeftRight, Banknote, CalendarDays, Circle, CreditCard, Landmark, LayoutGrid, ListChecks, MoonStar, Palette, PiggyBank, Shapes, SquareCheck, StickyNote, Wallet, Download as DownloadIcon, FileInput, ChartBarBig, Share2, QrCode } from 'lucide-react';

// Porch's own: a coin with the little house, and a paper plane that flies straight (PorchIcons.kt has the same)
const own = (...paths) => ({ size, strokeWidth, className, style, fill = 'none', ...rest }) => (
  <svg xmlns="http://www.w3.org/2000/svg" width={size} height={size} viewBox="0 0 24 24" fill={fill} stroke="currentColor" strokeWidth={strokeWidth} strokeLinecap="round" strokeLinejoin="round" className={className} style={style} {...rest}>
    {paths.map((d) => <path key={d} d={d} />)}
  </svg>
);
const PorchCoin = own('M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0Z', 'M8 11.6v3.5a1 1 0 0 0 1 1h6a1 1 0 0 0 1-1v-3.5a1 1 0 0 0-.35-.76l-3-2.55a1 1 0 0 0-1.3 0l-3 2.55a1 1 0 0 0-.35.76z');
// the row under every post: one set, all as tall as each other
const PaperPlane = own('M19.2 3.55a1 1 0 0 1 1.25 1.25l-4.8 15.1a1 1 0 0 1-1.86.1l-2.95-6.84-6.84-2.95a1 1 0 0 1 .1-1.86z', 'M20.1 3.9l-9.26 9.26');
const PostHeart = own('M12 20.2c-.5 0-.9-.2-1.3-.55C6.2 15.6 3.1 12.7 3.1 9.1a4.9 4.9 0 0 1 8.9-2.85A4.9 4.9 0 0 1 20.9 9.1c0 3.6-3.1 6.5-7.6 10.55-.4.35-.8.55-1.3.55z');
const PostComment = own('M7.6 19.3 3.6 20.4l1.1-4A8.6 8.6 0 1 1 7.6 19.3z');
const PostRepost = own('m16.8 3.2 3.4 3.4-3.4 3.4', 'M3.8 11.4v-.8a4 4 0 0 1 4-4h12.4', 'm7.2 20.8-3.4-3.4 3.4-3.4', 'M20.2 12.6v.8a4 4 0 0 1-4 4H3.8');
const PostSave = own('M6 5.6A2.1 2.1 0 0 1 8.1 3.5h7.8A2.1 2.1 0 0 1 18 5.6v14a.9.9 0 0 1-1.4.73L12 17.1l-4.6 3.23A.9.9 0 0 1 6 19.6z');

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
  heart: PostHeart,
  heartFilled: [PostHeart, true],
  comment: PostComment,
  repost: PostRepost,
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
  alert: CircleAlert,
  checkCircle: CircleCheck,
  verified: BadgeCheck,
  mic: Mic,
  micOff: MicOff,
  call: Phone,
  callEnd: PhoneOff,
  stop: Square,
  send: PaperPlane,
  download: DownloadIcon, fileIn: FileInput,
  play: Play,
  soundOff: VolumeX,
  sound: Volume2,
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
  qr: QrCode, share: Share2,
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
  rotate: RotateCw,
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
  bookmark: PostSave,
  bookmarkFilled: [PostSave, true],
  edit: Pencil,
  reply: Reply,
  copy: Copy,
  flag: Flag,
  clock: Clock,
  timer: Timer,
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
