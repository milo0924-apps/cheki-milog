import React from 'react';
import { Star } from 'lucide-react';
import { MemberItem, rgbCss } from '../types';

interface AvatarProps {
  member?: MemberItem | null;
  imageUrl?: string | null;
  size?: number;
  borderWidth?: number;
  showFavoriteBadge?: boolean;
}

export const Avatar: React.FC<AvatarProps> = ({
  member,
  imageUrl,
  size = 48,
  borderWidth = 2.5,
  showFavoriteBadge = false,
}) => {
  const color = rgbCss(member);
  return (
    <div
      className="relative shrink-0 select-none"
      style={{ width: size, height: size }}
    >
      {imageUrl ? (
        <img
          src={imageUrl}
          alt={member?.name ?? ''}
          className="w-full h-full rounded-full object-cover"
          style={{ border: `${borderWidth}px solid ${color}` }}
        />
      ) : (
        <div
          className="w-full h-full rounded-full flex items-center justify-center font-bold"
          style={{
            border: `${borderWidth}px solid ${color}`,
            backgroundColor: member ? `rgba(${member.red}, ${member.green}, ${member.blue}, 0.18)` : 'rgba(236,72,153,0.18)',
            color,
            fontSize: Math.max(12, Math.round(size * 0.4)),
          }}
        >
          {member?.name?.slice(0, 1) || '?'}
        </div>
      )}
      {showFavoriteBadge && member?.isFavorite && (
        <span className="absolute -bottom-0.5 -right-0.5 w-4 h-4 rounded-full bg-amber-500 text-white flex items-center justify-center ring-2 ring-white dark:ring-[#181a24]">
          <Star className="w-2.5 h-2.5 fill-current" />
        </span>
      )}
    </div>
  );
};
