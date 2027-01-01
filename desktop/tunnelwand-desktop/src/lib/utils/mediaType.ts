const AUDIO = /\.(mp3|m4a|m4b|aac|flac|wav|ogg|oga|opus|wma|aif|aiff|ape|wv|amr|mka|ac3|mid|midi|weba)$/i;

/** For lists that carry only a file name. Anything that reaches the player and is not audio is a video. */
export function playerMediaType(name: string): 'audio' | 'video' {
  return AUDIO.test(name) ? 'audio' : 'video';
}
