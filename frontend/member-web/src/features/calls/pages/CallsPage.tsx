import { useCallback, useEffect, useRef, useState } from 'react';
import {
  ConnectionState,
  Room,
  RoomEvent,
  Track,
  type LocalTrack,
  type LocalTrackPublication,
  type Participant,
  type RemoteParticipant,
  type RemoteTrack,
  type RemoteTrackPublication,
} from 'livekit-client';
import { useAuth } from '../../../app/providers/authContext';
import { groupsApi } from '../../groups/api/groupsApi';
import type { GroupSummary } from '../../groups/types';
import { EmptyState } from '../../../shared/components/EmptyState';
import { PageHeader } from '../../../shared/components/PageHeader';
import { StatusNotice } from '../../../shared/components/StatusNotice';
import { normalizeApiError } from '../../../shared/api/apiError';
import { callsApi } from '../api/callsApi';
import type { CallJoinResponse, CallSessionResponse, CallType } from '../types';
import '../styles/calls.css';

interface RemoteMediaState {
  identity: string;
  name: string;
  videoTrack: RemoteTrack | null;
  audioTrack: RemoteTrack | null;
  isMicMuted: boolean;
  isCamMuted: boolean;
  isSpeaking: boolean;
}

function formatCallError(err: unknown): string {
  return normalizeApiError(err).message;
}

function formatDuration(seconds: number): string {
  const mins = Math.floor(seconds / 60);
  const secs = seconds % 60;
  return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
}

function initialsFor(label: string): string {
  const cleaned = label.trim();
  if (!cleaned) return 'U';
  const parts = cleaned.split(/\s+/);
  if (parts.length >= 2) {
    return `${parts[0][0]}${parts[1][0]}`.toUpperCase();
  }
  return cleaned.slice(0, 2).toUpperCase();
}

function isMediaDevicesAvailable(): boolean {
  return (
    typeof navigator !== 'undefined' &&
    Boolean(navigator.mediaDevices) &&
    typeof navigator.mediaDevices.getUserMedia === 'function'
  );
}

function describeMediaError(err: unknown, device: 'microphone' | 'camera'): string {
  if (err && typeof err === 'object' && 'name' in err) {
    const name = String((err as { name: unknown }).name);
    if (name === 'NotAllowedError' || name === 'PermissionDeniedError') {
      return `${device === 'camera' ? 'Camera' : 'Microphone'} permission denied. Allow access in your browser settings to share it.`;
    }
    if (name === 'NotFoundError' || name === 'DevicesNotFoundError') {
      return `No ${device} device found on this computer.`;
    }
    if (name === 'NotReadableError' || name === 'TrackStartError') {
      return `${device === 'camera' ? 'Camera' : 'Microphone'} is already in use by another app or tab.`;
    }
  }
  if (err instanceof Error && err.message) {
    return `Unable to access ${device}: ${err.message}`;
  }
  return `Unable to access ${device}.`;
}

function RemoteVideoTile({ participant }: { participant: RemoteMediaState }) {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const audioRef = useRef<HTMLAudioElement | null>(null);

  const hasActiveVideo = Boolean(participant.videoTrack && !participant.isCamMuted);

  useEffect(() => {
    const el = videoRef.current;
    const track = participant.videoTrack;
    if (el && track && !participant.isCamMuted) {
      track.attach(el);
      return () => {
        track.detach(el);
      };
    }
    return undefined;
  }, [participant.videoTrack, participant.isCamMuted]);

  useEffect(() => {
    const el = audioRef.current;
    const track = participant.audioTrack;
    if (el && track) {
      track.attach(el);
      return () => {
        track.detach(el);
      };
    }
    return undefined;
  }, [participant.audioTrack]);

  const displayName = participant.name || `Participant ${participant.identity.slice(0, 8)}`;

  return (
    <div
      className={`cu-calls-tile ${participant.isSpeaking ? 'cu-calls-tile--speaking' : ''}`}
      data-testid={`remote-tile-${participant.identity}`}
    >
      {hasActiveVideo ? (
        <video ref={videoRef} className="cu-calls-video" autoPlay playsInline />
      ) : (
        <div className="cu-calls-avatar-fallback">
          <div className="cu-calls-avatar-circle">{initialsFor(displayName)}</div>
          <span className="cu-calls-avatar-note">
            {participant.isCamMuted ? 'Camera off' : 'No video'}
          </span>
        </div>
      )}
      <audio ref={audioRef} autoPlay />
      <div className="cu-calls-tile-overlay">
        <span className="cu-calls-tile-label">{displayName}</span>
        {participant.isMicMuted && <span className="cu-calls-state-badge">Muted</span>}
      </div>
    </div>
  );
}

function MicIcon({ muted }: { muted: boolean }) {
  return (
    <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      {muted ? (
        <>
          <line x1="2" y1="2" x2="22" y2="22" />
          <path d="M18.89 13.23A7.12 7.12 0 0 0 19 12v-2" />
          <path d="M5 10v2a7 7 0 0 0 12 5" />
          <path d="M15 9.34V5a3 3 0 0 0-5.68-1.33" />
          <path d="M9 9v3a3 3 0 0 0 5.12 2.12" />
          <line x1="12" y1="19" x2="12" y2="22" />
        </>
      ) : (
        <>
          <path d="M12 2a3 3 0 0 0-3 3v7a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3Z" />
          <path d="M19 10v2a7 7 0 0 1-14 0v-2" />
          <line x1="12" y1="19" x2="12" y2="22" />
        </>
      )}
    </svg>
  );
}

function CameraIcon({ off }: { off: boolean }) {
  return (
    <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      {off ? (
        <>
          <path d="M10.66 6H14a2 2 0 0 1 2 2v2.5l5.248-3.062A.5.5 0 0 1 22 7.87v8.196" />
          <path d="M16 16a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h2" />
          <line x1="2" y1="2" x2="22" y2="22" />
        </>
      ) : (
        <>
          <path d="m16 13 5.223 3.482a.5.5 0 0 0 .777-.416V7.87a.5.5 0 0 0-.752-.432L16 10.5" />
          <rect x="2" y="6" width="14" height="12" rx="2" />
        </>
      )}
    </svg>
  );
}

export function CallsPage() {
  const { user } = useAuth();
  const [groups, setGroups] = useState<GroupSummary[]>([]);
  const [selectedGroupId, setSelectedGroupId] = useState<string>('');
  const [calls, setCalls] = useState<CallSessionResponse[]>([]);
  const [loading, setLoading] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);
  const [mediaWarning, setMediaWarning] = useState<string | null>(null);
  const [statusMessage, setStatusMessage] = useState<string | null>(null);

  const [activeCall, setActiveCall] = useState<CallSessionResponse | null>(null);
  const [connState, setConnState] = useState<ConnectionState>(ConnectionState.Disconnected);
  const [isConnecting, setIsConnecting] = useState<boolean>(false);
  const [micEnabled, setMicEnabled] = useState<boolean>(false);
  const [camEnabled, setCamEnabled] = useState<boolean>(false);
  const [localVideoTrack, setLocalVideoTrack] = useState<LocalTrack | null>(null);
  const [remoteParticipants, setRemoteParticipants] = useState<RemoteMediaState[]>([]);
  const [activeSpeakerIds, setActiveSpeakerIds] = useState<Set<string>>(new Set());
  const [elapsedSeconds, setElapsedSeconds] = useState<number>(0);

  const roomRef = useRef<Room | null>(null);
  const localVideoRef = useRef<HTMLVideoElement | null>(null);
  const mountedRef = useRef<boolean>(true);
  const speakersRef = useRef<Set<string>>(new Set());

  // Attach the actual local video track whenever the <video> element or track updates.
  // Storing the track in state avoids the race where LocalTrackPublished fires before
  // the active-call <video> element is mounted in the DOM.
  useEffect(() => {
    const el = localVideoRef.current;
    if (el && localVideoTrack && camEnabled) {
      localVideoTrack.attach(el);
      return () => {
        localVideoTrack.detach(el);
      };
    }
    return undefined;
  }, [localVideoTrack, camEnabled, activeCall]);

  // Live call duration timer
  useEffect(() => {
    if (!activeCall || connState !== ConnectionState.Connected) {
      return undefined;
    }
    const startedMs = new Date(activeCall.startedAt).getTime();
    const update = () => {
      const diff = Math.max(0, Math.floor((Date.now() - startedMs) / 1000));
      setElapsedSeconds(diff);
    };
    update();
    const timer = window.setInterval(update, 1000);
    return () => window.clearInterval(timer);
  }, [activeCall, connState]);

  const detachAndDisconnectRoom = useCallback(async () => {
    const room = roomRef.current;
    roomRef.current = null;
    if (room) {
      try {
        room.removeAllListeners();
        room.localParticipant.trackPublications.forEach((pub: LocalTrackPublication) => {
          if (pub.track) {
            if (localVideoRef.current) {
              pub.track.detach(localVideoRef.current);
            }
            pub.track.stop();
          }
        });
        await room.disconnect();
      } catch {
        // Ignore teardown errors during unmount/leave
      }
    }
    if (mountedRef.current) {
      setLocalVideoTrack(null);
      setRemoteParticipants([]);
      setMicEnabled(false);
      setCamEnabled(false);
      setElapsedSeconds(0);
      setConnState(ConnectionState.Disconnected);
    }
  }, []);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
      void detachAndDisconnectRoom();
    };
  }, [detachAndDisconnectRoom]);

  const loadGroupCalls = useCallback(async (groupId: string) => {
    if (!groupId) {
      setCalls([]);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const list = await callsApi.listGroupCalls(groupId);
      if (mountedRef.current) {
        setCalls(list);
      }
    } catch (err) {
      if (mountedRef.current) {
        setError(formatCallError(err));
      }
    } finally {
      if (mountedRef.current) {
        setLoading(false);
      }
    }
  }, []);

  useEffect(() => {
    if (!user?.id) return;
    let cancelled = false;
    groupsApi
      .listGroupsForMember(user.id)
      .then((list) => {
        if (cancelled) return;
        setGroups(list);
        if (list.length > 0) {
          setSelectedGroupId((prev) => prev || list[0].groupId);
        }
      })
      .catch((err) => {
        if (!cancelled) setError(formatCallError(err));
      });
    return () => {
      cancelled = true;
    };
  }, [user?.id]);

  useEffect(() => {
    if (!selectedGroupId) return;
    let cancelled = false;
    callsApi
      .listGroupCalls(selectedGroupId)
      .then((list) => {
        if (!cancelled) {
          setCalls(list);
          setError(null);
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setError(formatCallError(err));
        }
      });
    return () => {
      cancelled = true;
    };
  }, [selectedGroupId]);

  const syncAllRemoteParticipants = useCallback((room: Room) => {
    if (!mountedRef.current) return;
    const next: RemoteMediaState[] = [];
    room.remoteParticipants.forEach((participant: RemoteParticipant) => {
      let videoTrack: RemoteTrack | null = null;
      let audioTrack: RemoteTrack | null = null;
      let isMicMuted = true;
      let isCamMuted = true;

      participant.trackPublications.forEach((pub: RemoteTrackPublication) => {
        if (pub.kind === Track.Kind.Video) {
          isCamMuted = pub.isMuted || !pub.track;
          if (pub.isSubscribed && pub.track) {
            videoTrack = pub.track;
          }
        } else if (pub.kind === Track.Kind.Audio) {
          isMicMuted = pub.isMuted || !pub.track;
          if (pub.isSubscribed && pub.track) {
            audioTrack = pub.track;
          }
        }
      });

      next.push({
        identity: participant.identity,
        name: participant.name || `Participant ${participant.identity.slice(0, 8)}`,
        videoTrack,
        audioTrack,
        isMicMuted,
        isCamMuted,
        isSpeaking: speakersRef.current.has(participant.identity),
      });
    });
    setRemoteParticipants(next);
  }, []);

  const syncLocalVideoTrack = useCallback((room: Room) => {
    if (!mountedRef.current) return;
    const camPub = room.localParticipant.getTrackPublication(Track.Source.Camera);
    const track = camPub?.track ?? null;
    setLocalVideoTrack(track);
    setCamEnabled(Boolean(track && !camPub?.isMuted));
    const micPub = room.localParticipant.getTrackPublication(Track.Source.Microphone);
    setMicEnabled(Boolean(micPub?.track && !micPub?.isMuted));
  }, []);

  const acquireLocalMedia = useCallback(async (room: Room, wantVideo: boolean) => {
    if (!isMediaDevicesAvailable()) {
      setMediaWarning(
        'Camera and microphone are unavailable in this browser context. Open CircleUp on http://localhost:5173 or HTTPS to share audio and video. You remain connected in listen-only mode.',
      );
      setMicEnabled(false);
      setCamEnabled(false);
      setLocalVideoTrack(null);
      return;
    }

    const warnings: string[] = [];

    try {
      await room.localParticipant.setMicrophoneEnabled(true);
      if (mountedRef.current) setMicEnabled(true);
    } catch (err) {
      warnings.push(describeMediaError(err, 'microphone'));
      if (mountedRef.current) setMicEnabled(false);
    }

    if (wantVideo) {
      try {
        await room.localParticipant.setCameraEnabled(true);
        const camPub = room.localParticipant.getTrackPublication(Track.Source.Camera);
        if (mountedRef.current) {
          setLocalVideoTrack(camPub?.track ?? null);
          setCamEnabled(Boolean(camPub?.track));
        }
      } catch (err) {
        warnings.push(describeMediaError(err, 'camera'));
        if (mountedRef.current) {
          setCamEnabled(false);
          setLocalVideoTrack(null);
        }
      }
    } else if (mountedRef.current) {
      setCamEnabled(false);
      setLocalVideoTrack(null);
    }

    if (warnings.length > 0 && mountedRef.current) {
      setMediaWarning(warnings.join(' '));
    }
  }, []);

  const connectToLiveKit = useCallback(
    async (joinResp: CallJoinResponse) => {
      await detachAndDisconnectRoom();
      setMediaWarning(null);
      setActiveCall(joinResp.call);
      setIsConnecting(true);

      const room = new Room({ adaptiveStream: true, dynacast: true });
      roomRef.current = room;

      const syncRemote = () => syncAllRemoteParticipants(room);
      const syncLocal = () => syncLocalVideoTrack(room);

      room.on(RoomEvent.ConnectionStateChanged, (state) => {
        if (mountedRef.current) setConnState(state);
      });
      room.on(RoomEvent.ParticipantConnected, syncRemote);
      room.on(RoomEvent.ParticipantDisconnected, syncRemote);
      room.on(RoomEvent.TrackSubscribed, syncRemote);
      room.on(RoomEvent.TrackUnsubscribed, syncRemote);
      room.on(RoomEvent.TrackMuted, (pub, participant) => {
        if (participant === room.localParticipant) syncLocal();
        else if (pub) syncRemote();
      });
      room.on(RoomEvent.TrackUnmuted, (pub, participant) => {
        if (participant === room.localParticipant) syncLocal();
        else if (pub) syncRemote();
      });
      room.on(RoomEvent.LocalTrackPublished, syncLocal);
      room.on(RoomEvent.LocalTrackUnpublished, syncLocal);
      room.on(RoomEvent.ActiveSpeakersChanged, (speakers: Participant[]) => {
        const ids = new Set(speakers.map((s) => s.identity));
        speakersRef.current = ids;
        if (mountedRef.current) {
          setActiveSpeakerIds(ids);
          syncRemote();
        }
      });
      room.on(RoomEvent.Disconnected, () => {
        if (mountedRef.current && roomRef.current === room) {
          setConnState(ConnectionState.Disconnected);
          setRemoteParticipants([]);
          setLocalVideoTrack(null);
        }
      });

      try {
        await room.connect(joinResp.livekitUrl, joinResp.livekitToken);
        if (!mountedRef.current || roomRef.current !== room) {
          await room.disconnect();
          return;
        }
        syncAllRemoteParticipants(room);
        await acquireLocalMedia(room, joinResp.call.callType === 'VIDEO');
        if (mountedRef.current) {
          setStatusMessage(
            `Connected to ${joinResp.call.callType.toLowerCase()} room.`,
          );
        }
      } finally {
        if (mountedRef.current) {
          setIsConnecting(false);
        }
      }
    },
    [acquireLocalMedia, detachAndDisconnectRoom, syncAllRemoteParticipants, syncLocalVideoTrack],
  );

  const handleStartCall = async (callType: CallType) => {
    if (!selectedGroupId || isConnecting) return;
    setError(null);
    setMediaWarning(null);
    setStatusMessage(null);
    try {
      const resp = await callsApi.startCall({ groupId: selectedGroupId, callType });
      await connectToLiveKit(resp);
      await loadGroupCalls(selectedGroupId);
    } catch (err) {
      await detachAndDisconnectRoom();
      setActiveCall(null);
      setError(formatCallError(err));
    }
  };

  const handleJoinCall = async (callId: string) => {
    if (isConnecting) return;
    setError(null);
    setMediaWarning(null);
    setStatusMessage(null);
    try {
      const resp = await callsApi.joinCall(callId);
      await connectToLiveKit(resp);
      await loadGroupCalls(selectedGroupId);
    } catch (err) {
      await detachAndDisconnectRoom();
      setActiveCall(null);
      setError(formatCallError(err));
    }
  };

  const handleToggleMic = async () => {
    const room = roomRef.current;
    if (!room) return;
    if (!isMediaDevicesAvailable()) {
      setMediaWarning(
        'Microphone requires HTTPS or http://localhost:5173.',
      );
      return;
    }
    const next = !micEnabled;
    try {
      await room.localParticipant.setMicrophoneEnabled(next);
      setMicEnabled(next);
      setMediaWarning(null);
    } catch (err) {
      setMediaWarning(describeMediaError(err, 'microphone'));
    }
  };

  const handleToggleCam = async () => {
    const room = roomRef.current;
    if (!room) return;
    if (!isMediaDevicesAvailable()) {
      setMediaWarning(
        'Camera requires HTTPS or http://localhost:5173.',
      );
      return;
    }
    const next = !camEnabled;
    try {
      await room.localParticipant.setCameraEnabled(next);
      syncLocalVideoTrack(room);
      setMediaWarning(null);
    } catch (err) {
      setMediaWarning(describeMediaError(err, 'camera'));
    }
  };

  const handleLeaveCall = async () => {
    if (!activeCall) return;
    const callId = activeCall.id;
    setError(null);
    setMediaWarning(null);
    await detachAndDisconnectRoom();
    try {
      await callsApi.leaveCall(callId);
      setStatusMessage('You left the call.');
    } catch (err) {
      setError(formatCallError(err));
    } finally {
      setActiveCall(null);
      await loadGroupCalls(selectedGroupId);
    }
  };

  const handleEndCall = async () => {
    if (!activeCall) return;
    const callId = activeCall.id;
    setError(null);
    setMediaWarning(null);
    await detachAndDisconnectRoom();
    try {
      await callsApi.endCall(callId);
      setStatusMessage('Call ended for all participants.');
    } catch (err) {
      setError(formatCallError(err));
    } finally {
      setActiveCall(null);
      await loadGroupCalls(selectedGroupId);
    }
  };

  const isCreator = Boolean(activeCall && user?.id && activeCall.createdByUserId === user.id);
  const selectedGroupName = groups.find((g) => g.groupId === selectedGroupId)?.name ?? 'Group Call';
  const isConnected = connState === ConnectionState.Connected;
  const connectedCount = (isConnected ? 1 : 0) + remoteParticipants.length;
  const localLabel = user?.email ? user.email.split('@')[0] : 'You';
  const localIsSpeaking = Boolean(user?.id && activeSpeakerIds.has(user.id));

  const connectionLabel =
    connState === ConnectionState.Connected
      ? 'Connected'
      : connState === ConnectionState.Reconnecting
        ? 'Reconnecting...'
        : connState === ConnectionState.Connecting || isConnecting
          ? 'Connecting...'
          : 'Disconnected';

  return (
    <section className="cu-calls-page">
      <PageHeader
        title="Group Calls"
        subtitle="Real-time audio and video calls powered by LiveKit WebRTC."
      />

      {error && <StatusNotice tone="danger" title="Call error" message={error} />}
      {mediaWarning && <StatusNotice tone="warning" title="Media notice" message={mediaWarning} />}
      {statusMessage && !activeCall && (
        <StatusNotice tone="neutral" title="Call status" message={statusMessage} />
      )}

      <div className="cu-calls-card">
        <div className="cu-calls-launcher">
          <div className="cu-calls-group-field">
            <label htmlFor="calls-group-select" className="cu-calls-label">
              Group
            </label>
            <select
              id="calls-group-select"
              className="cu-input"
              value={selectedGroupId}
              onChange={(e) => setSelectedGroupId(e.target.value)}
              disabled={Boolean(activeCall)}
            >
              {groups.map((g) => (
                <option key={g.groupId} value={g.groupId}>
                  {g.name}
                </option>
              ))}
            </select>
          </div>
          <div className="cu-calls-launcher-actions">
            <button
              type="button"
              className="cu-btn cu-btn-primary"
              disabled={!selectedGroupId || Boolean(activeCall) || isConnecting}
              onClick={() => void handleStartCall('AUDIO')}
            >
              Start Audio Call
            </button>
            <button
              type="button"
              className="cu-btn cu-btn-primary"
              disabled={!selectedGroupId || Boolean(activeCall) || isConnecting}
              onClick={() => void handleStartCall('VIDEO')}
            >
              Start Video Call
            </button>
            <button
              type="button"
              className="cu-btn cu-btn-secondary"
              disabled={!selectedGroupId || loading}
              onClick={() => void loadGroupCalls(selectedGroupId)}
            >
              Refresh
            </button>
          </div>
        </div>
      </div>

      {activeCall && (
        <div className="cu-calls-stage" data-testid="active-call-panel">
          <div className="cu-calls-stage-header">
            <div className="cu-calls-stage-title">
              <span className="cu-calls-stage-group">{selectedGroupName}</span>
              <span className="cu-calls-pill cu-calls-pill--amber">{activeCall.callType}</span>
              <span
                className={`cu-calls-pill ${isConnected ? 'cu-calls-pill--live' : 'cu-calls-pill--warn'}`}
              >
                <span className="cu-calls-dot" />
                {connectionLabel}
              </span>
            </div>
            <div className="cu-calls-stage-metrics">
              <span data-testid="connected-count">
                {connectedCount} connected
              </span>
              <span>·</span>
              <span>{formatDuration(elapsedSeconds)}</span>
            </div>
          </div>

          <div
            className={`cu-calls-grid ${remoteParticipants.length === 0 ? 'cu-calls-grid--solo' : ''}`}
          >
            <div
              className={`cu-calls-tile ${localIsSpeaking ? 'cu-calls-tile--speaking' : ''}`}
              data-testid="local-video-tile"
            >
              {camEnabled && localVideoTrack ? (
                <video
                  ref={localVideoRef}
                  className="cu-calls-video cu-calls-video--mirror"
                  autoPlay
                  playsInline
                  muted
                />
              ) : (
                <div className="cu-calls-avatar-fallback">
                  <div className="cu-calls-avatar-circle">{initialsFor(localLabel)}</div>
                  <span className="cu-calls-avatar-note">
                    {isConnecting ? 'Connecting media...' : 'Camera off'}
                  </span>
                </div>
              )}
              <div className="cu-calls-tile-overlay">
                <span className="cu-calls-tile-label">You ({localLabel})</span>
                {!micEnabled && <span className="cu-calls-state-badge">Muted</span>}
              </div>
            </div>

            {remoteParticipants.map((p) => (
              <RemoteVideoTile key={p.identity} participant={p} />
            ))}
          </div>

          {isConnected && remoteParticipants.length === 0 && (
            <div className="cu-calls-waiting-banner">
              Waiting for other group members to join this call.
            </div>
          )}

          <div className="cu-calls-control-bar">
            <button
              type="button"
              className={`cu-calls-ctrl-btn ${!micEnabled ? 'cu-calls-ctrl-btn--off' : ''}`}
              onClick={() => void handleToggleMic()}
              aria-label={micEnabled ? 'Mute microphone' : 'Unmute microphone'}
              disabled={!isConnected}
            >
              <MicIcon muted={!micEnabled} />
              {micEnabled ? 'Mute' : 'Unmute'}
            </button>
            <button
              type="button"
              className={`cu-calls-ctrl-btn ${!camEnabled ? 'cu-calls-ctrl-btn--off' : ''}`}
              onClick={() => void handleToggleCam()}
              aria-label={camEnabled ? 'Disable camera' : 'Enable camera'}
              disabled={!isConnected}
            >
              <CameraIcon off={!camEnabled} />
              {camEnabled ? 'Camera Off' : 'Camera On'}
            </button>
            <button
              type="button"
              className="cu-calls-ctrl-btn cu-calls-ctrl-btn--leave"
              onClick={() => void handleLeaveCall()}
              aria-label="Leave call"
            >
              Leave Call
            </button>
            {isCreator && (
              <button
                type="button"
                className="cu-calls-ctrl-btn cu-calls-ctrl-btn--end"
                onClick={() => void handleEndCall()}
                aria-label="End call for everyone"
              >
                End Call
              </button>
            )}
          </div>
        </div>
      )}

      <div className="cu-calls-card">
        <h3 className="cu-calls-section-title">Group Call History</h3>
        {loading ? (
          <p className="cu-calls-muted">Loading calls...</p>
        ) : calls.length === 0 ? (
          <EmptyState
            icon={<span aria-hidden="true">📞</span>}
            title="No calls yet"
            description="Start an audio or video call with members of this group."
          />
        ) : (
          <div className="cu-calls-history-list">
            {calls.map((c) => (
              <div key={c.id} className="cu-calls-history-row">
                <div className="cu-calls-history-meta">
                  <div className="cu-calls-history-heading">
                    <span>{c.callType} Call</span>
                    <span
                      className={`cu-calls-status-tag ${c.status === 'ACTIVE' ? 'cu-calls-status-tag--active' : ''}`}
                    >
                      {c.status}
                    </span>
                  </div>
                  <span className="cu-calls-muted">
                    Started {new Date(c.startedAt).toLocaleString()} · {c.participants.length} joined (history)
                  </span>
                </div>
                {c.status === 'ACTIVE' && (!activeCall || activeCall.id !== c.id) && (
                  <button
                    type="button"
                    className="cu-btn cu-btn-primary"
                    disabled={isConnecting}
                    onClick={() => void handleJoinCall(c.id)}
                  >
                    Join Call
                  </button>
                )}
              </div>
            ))}
          </div>
        )}
      </div>
    </section>
  );
}
