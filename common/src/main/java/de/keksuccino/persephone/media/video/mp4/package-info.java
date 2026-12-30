/**
 * Reads MP4 files. {@link Mp4Demuxer} is the only class that others need, and {@link de.keksuccino.persephone.media.video.Demuxers#open} creates it.<br><br>
 *
 * These words of the format are used by all classes:
 * <ul>
 *     <li>Box: a part of the file with a size and a type of four characters, like moov. Boxes can contain other boxes. {@link BoxReader} reads them.</li>
 *     <li><b>Sample: one encoded frame of the video, or one encoded piece of audio.</b> So it's everything that becomes one packet. In the rest of the video code, a sample is a single number of the
 *     sound instead. PCM is the exception: a sample only has one number for every channel there, so {@link PcmPiece} makes one packet out of many samples.</li>
 *     <li>Sample entry, also called description: the codec of some samples and its settings. A track can have several.</li>
 *     <li>Chunk: samples of the same track that are stored directly behind each other.</li>
 *     <li>Movie: the header of the file (moov), with lists of the samples of all tracks.</li>
 *     <li>Movie fragment: a small header of its own (moof) for the next part of the video, often a few seconds. Streams and recordings are often made of them. The lists in the movie are empty then,
 *     or only have the first samples.</li>
 *     <li>Edit list: tells which parts of a track get played at which time. The times of the samples without it are called times of the media. With it, they are times of the video.</li>
 *     <li>Tick: the unit of the times in the file. The movie and every track have their own number of ticks per second, which is called time scale. {@link MediaTime} converts them.</li>
 *     <li>Decoding time: when a sample gets decoded. It can get shown a bit later, and {@link TimeOffsets} has the difference.</li>
 * </ul>
 * {@link Movie} and {@link TrackBox} read the header of the file, and {@link MediaTracks} describes its tracks for everybody else. After that, every track gets read on its own:
 * <ul>
 *     <li>{@link SampleTable} knows the samples that the header describes, {@link FragmentReader} the ones in movie fragments. Both only read small parts of the lists in the file, no matter how long the
 *     video is.</li>
 *     <li>{@link SampleReader} goes through all of them in order, and {@link SampleSearch} finds the one for a time.</li>
 *     <li>{@link PacketReader} turns samples into packets, with the times from the {@link EditList}. {@link SubtitlePackets} does that for subtitles, where one sample can become several packets.</li>
 * </ul>
 * Every box of the specification (ISO/IEC 14496-12) belongs to one class:
 * <ul>
 *     <li>moov, mvhd, mvex, mehd: {@link Movie}</li>
 *     <li>trak and the small boxes in it, like tkhd, mdhd, hdlr, udta: {@link TrackBox}</li>
 *     <li>stsd: {@link SampleDescription}, with {@link AudioSetup} for audio, {@link CodecSetup} and {@link ElementaryStream} for the setup data of the codecs, and {@link SubtitleSetup} for the one of
 *     subtitles</li>
 *     <li>chnl, and chan of QuickTime: {@link ChannelLayouts}</li>
 *     <li>elst: {@link EditList}</li>
 *     <li>stbl, stco, co64, stss: {@link SampleTable}, with {@link DecodingTimes} (stts), {@link TimeOffsets} (ctts), {@link SampleChunks} (stsc) and {@link SampleSizes} (stsz, stz2)</li>
 *     <li>moof: {@link FragmentReader}, with {@link TrackFragmentHeader} (traf, tfhd, tfdt), {@link TrackRun} (trun) and {@link FragmentDefaults} (trex)</li>
 *     <li>sidx, mfra, tfra: {@link FragmentIndex}</li>
 *     <li>chpl, and the tracks that chap in tref points to: {@link MovieChapters} and {@link ChapterTrack}. These are the chapters of the video. They are in other specifications or in none.</li>
 * </ul>
 */
package de.keksuccino.persephone.media.video.mp4;
