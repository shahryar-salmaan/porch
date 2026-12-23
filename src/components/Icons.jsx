// Every icon on the website comes from here, so they all look the same.
// They are from Lucide (lucide.dev), a free open-source icon set used by many
// modern apps. Use: <Icon name="heart" size={20} />. Add a new one to the list below.
import {
  ArrowDown, ArrowLeft, ArrowUp, Award, Bookmark, BadgeCheck, Ban, Bot, Code, EyeOff, Flame, Gamepad2, Moon, Music, Rocket, Smile, Sparkles, Trophy, Zap, Bell, BellOff, Briefcase, Cake, Camera, Check, ChevronLeft, ChevronRight, CircleCheck, Clock, Copy,
  Crown, Ellipsis, Eye, FileText, Flag, Globe, GraduationCap, Heart, House, Image, ImagePlay, Info, Laptop, Link,
  Lock, LogOut, Mail, MailOpen, Map, MapPin, Pin, MessageCircle, Mic, PenLine, Pause, Pencil, Play, Plus, Repeat2,
  Reply, Search, Send, Settings, Shield, Smartphone, Sprout, Square, Star, Sticker, Tag, Trash2, UserPlus, UserRound,
  Users, X, Coins, Download as DownloadIcon, ChartBarBig,
} from 'lucide-react';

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
  close: X,
  coins: Coins,
  check: Check,
  checkCircle: CircleCheck,
  verified: BadgeCheck,
  mic: Mic,
  stop: Square,
  send: Send,
  download: DownloadIcon,
  play: Play,
  pause: Pause,
  trash: Trash2,
  markRead: MailOpen,
  markUnread: Mail,
  info: Info,
  lock: Lock,
  pin: MapPin,
  pushpin: Pin,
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
