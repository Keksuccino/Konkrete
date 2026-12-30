/**
 * Reads Matroska files (RFC 9559), which includes MKV and WebM. {@link MatroskaDemuxer} is the only class that others need, and {@link de.keksuccino.persephone.media.video.Demuxers#open} creates
 * it.<br>
 * A file is a tree of EBML elements (RFC 8794). Every element has an ID, a size and a value, and the value can consist of more elements. {@link EbmlReader} reads them, and {@link ElementIds} has
 * their IDs. This is what the elements are for, and which classes read them:
 * <ul>
 *     <li>EBML: the start of every file. Tells if it's a Matroska file at all: {@link Segment}</li>
 *     <li>Segment: contains everything below. {@link Segment} reads all of it that is needed before playback starts.</li>
 *     <li>SeekHead: the positions of the other elements: {@link Segment}</li>
 *     <li>Info: the duration of the video and the length of a tick: {@link Segment}</li>
 *     <li>Tracks: the codec and the settings of every track: {@link SegmentTracks} with one {@link TrackEntry} per track, {@link VideoSettings}, {@link CodecIds} and {@link ContentEncoding}</li>
 *     <li>Cluster: a piece of the video, normally a few seconds, with its own timestamp. The data of all tracks is in here, split into blocks: {@link ClusterFinder},
 *     {@link BlockReader}, and {@link WebVttBlocks} for one kind of subtitles that needs more than the block itself</li>
 *     <li>Cues: the index of the file. Tells which time is in which cluster, and is often at the end: {@link CueReader}, {@link CueTable} for the video and {@link SubtitleIndex} for subtitles</li>
 *     <li>Attachments: files inside of the file, like fonts for the subtitles: {@link AttachmentReader}</li>
 *     <li>Chapters: the names and times of the parts of the video, in one or more lists. {@link ChapterReader} chooses the best one, and explains what happens with ordered chapters and links to other
 *     files.</li>
 * </ul>
 * These words are used by all classes:
 * <ul>
 *     <li>Block: one or more frames of a single track, with a time relative to the cluster. It's either a SimpleBlock, or a Block inside of a BlockGroup, which can also tell its duration.</li>
 *     <li>Lacing: how several frames are stored in one block. Mostly used for audio, whose frames are very small: {@link FrameLacing}</li>
 *     <li>Tick: the unit of the times in the file, normally one millisecond. {@link Segment} converts them.</li>
 *     <li>Unknown size: segments and clusters of live recordings don't tell where they end, because the program that wrote them didn't know it yet.</li>
 * </ul>
 * For playing, {@link TrackReader} puts all of it together: {@link SegmentSearch} finds the position for a time, {@link BlockReader} goes from block to block, and {@link BlockUnpacker} turns the
 * blocks of the selected tracks into packets.
 */
package de.keksuccino.persephone.media.video.matroska;
