/// Shared contract. Change only after telling the team. Holds no photo data.
class PoseDto {
  final String id, ownerId, visibility, status;
  final List<String> tags;
  final int people, version;
  final List<Map<String, double>> landmarks; // people * 33 entries of x, y, z, visibility

  const PoseDto({
    required this.id,
    required this.ownerId,
    this.visibility = 'private',
    this.status = 'pending',
    this.tags = const [],
    this.people = 1,
    required this.landmarks,
    this.version = 1,
  });

  factory PoseDto.fromJson(Map<String, dynamic> j) => PoseDto(
        id: j['id'] as String,
        ownerId: j['ownerId'] as String,
        visibility: j['visibility'] as String,
        status: j['status'] as String,
        tags: List<String>.from(j['tags'] as List),
        people: j['people'] as int,
        version: j['version'] as int,
        landmarks: (j['landmarks'] as List)
            .map((e) => (e as Map).map((k, v) => MapEntry(k as String, (v as num).toDouble())))
            .toList(),
      );

  Map<String, dynamic> toJson() => {
        'id': id, 'ownerId': ownerId, 'visibility': visibility, 'status': status,
        'tags': tags, 'people': people, 'landmarks': landmarks, 'version': version,
      };
}
